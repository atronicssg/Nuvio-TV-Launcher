package com.nuvio.tv.core.server

/** The phone page for [FileTransferServer]: pick or drop files, each sent in turn with its own progress bar. */
internal object FileTransferWebPage {
    fun html(title: String, folder: String): String = """<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="dark"><title>${'$'}{TITLE}</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#0A1020;color:#E8EEF8;font:16px/1.5 system-ui,sans-serif}
main{max-width:640px;margin:0 auto;padding:28px 18px 60px}
.eyebrow{color:#4C8DFF;font:500 12px/1 ui-monospace,monospace;letter-spacing:.12em;text-transform:uppercase;margin-bottom:14px;display:flex;align-items:center;gap:10px}
.eyebrow:before{content:"";width:18px;height:3px;background:#4C8DFF;transform:skewX(-35deg)}
h1{font-size:30px;line-height:1.1;margin:0 0 8px}p{color:#9AA7BD;margin:0 0 22px}
.drop{border:1px dashed #243049;background:#0D1422;padding:34px 18px;text-align:center;margin-bottom:18px}
.drop.over{border-color:#4C8DFF}
button{font:600 16px system-ui,sans-serif;background:#4C8DFF;color:#04122B;border:0;padding:13px 24px;cursor:pointer;
clip-path:polygon(0 0,100% 0,100% calc(100% - 12px),calc(100% - 12px) 100%,0 100%)}
.row{background:#0D1422;border:1px solid #1F2B42;padding:12px 14px;margin-bottom:10px}
.name{display:flex;justify-content:space-between;gap:12px;font-size:15px}.name span:first-child{overflow-wrap:anywhere}
.state{color:#9AA7BD;white-space:nowrap}.state.ok{color:#4C8DFF}.state.err{color:#FF8F85}
.bar{height:4px;background:#1F2B42;margin-top:10px}.bar i{display:block;height:100%;width:0;background:#4C8DFF}
</style></head><body><main>
<div class="eyebrow">${'$'}{TITLE}</div>
<h1>Send files to your TV</h1>
<p>Pick files or drop them here. They are saved to Downloads / ${'$'}{FOLDER} on the TV. Keep this page open until they finish.</p>
<div class="drop" id="drop"><button id="pick" type="button">Choose files</button>
<input id="file" type="file" multiple hidden></div>
<div id="list"></div>
<script>
(function(){
var base=location.pathname.replace(/\/?${'$'}/,'/'),list=document.getElementById('list'),queue=[],busy=false;
function size(n){return n>1073741824?(n/1073741824).toFixed(1)+' GB':n>1048576?(n/1048576).toFixed(1)+' MB':Math.max(1,Math.round(n/1024))+' KB'}
function add(file){
 var row=document.createElement('div');row.className='row';
 var name=document.createElement('div');name.className='name';
 var a=document.createElement('span');a.textContent=file.name+' ('+size(file.size)+')';
 var s=document.createElement('span');s.className='state';s.textContent='Waiting';
 name.appendChild(a);name.appendChild(s);
 var bar=document.createElement('div');bar.className='bar';var fill=document.createElement('i');bar.appendChild(fill);
 row.appendChild(name);row.appendChild(bar);list.appendChild(row);
 queue.push({file:file,s:s,fill:fill});next();
}
function done(it,ok,msg){it.s.textContent=msg;it.s.className='state '+(ok?'ok':'err');busy=false;next()}
function next(){
 if(busy||!queue.length)return;busy=true;var it=queue.shift();it.s.textContent='Sending';
 var x=new XMLHttpRequest();x.open('POST',base+'upload?name='+encodeURIComponent(it.file.name));
 x.upload.onprogress=function(e){if(e.lengthComputable)it.fill.style.width=(e.loaded/e.total*100)+'%'};
 x.onload=function(){
  if(x.status===200){it.fill.style.width='100%';done(it,true,'Saved')}
  else if(x.status===507)done(it,false,'TV storage is full');
  else if(x.status===413)done(it,false,'Too large');
  else if(x.status===403||x.status===404)done(it,false,'Session ended. Reopen it on the TV.');
  else done(it,false,'Failed')};
 x.onerror=function(){done(it,false,'Connection lost')};
 x.send(it.file);
}
function take(files){for(var i=0;i<files.length;i++)add(files[i])}
var input=document.getElementById('file'),drop=document.getElementById('drop');
document.getElementById('pick').onclick=function(){input.click()};
input.onchange=function(){take(input.files);input.value=''};
drop.ondragover=function(e){e.preventDefault();drop.className='drop over'};
drop.ondragleave=function(){drop.className='drop'};
drop.ondrop=function(e){e.preventDefault();drop.className='drop';take(e.dataTransfer.files)};
})();
</script></main></body></html>"""
        .replace("${'$'}{TITLE}", title.jsEscapedHtml())
        .replace("${'$'}{FOLDER}", folder.jsEscapedHtml())

    private fun String.jsEscapedHtml(): String =
        replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
