package com.nuvio.tv.core.server

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import fi.iki.elonen.NanoHTTPD
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

/**
 * Wireless file transfer: a LAN page, opened from the QR on the TV, that sends files from a phone or
 * PC to the TV's Downloads folder (`Download/Nuvio AT`). One instance is one session with its own
 * 128-bit token (every route lives under `/f/<token>/`); it runs only while the TV's panel is open.
 *
 * Routes: `GET /f/<t>/` the page; `POST /f/<t>/upload?name=<file name>` the raw file body. The body
 * is streamed straight to storage in 64 KB pieces, never held in memory, so a large video is fine.
 * Every request first passes [rejectUntrustedRequest] (own-address Host, same-origin POST).
 */
class FileTransferServer internal constructor(
    private val context: Context,
    private val token: String,
    private val pageHtml: () -> String,
    private val onReceived: (name: String, bytes: Long, uri: Uri) -> Unit,
    port: Int
) : NanoHTTPD(null, port) {

    /** The address the QR encodes, on this device's [ip]. */
    fun url(ip: String): String = "http://$ip:$listeningPort$PATH_PREFIX$token/"

    override fun serve(session: IHTTPSession): Response = route(session).withTokenPathHeaders(session.method)

    private fun route(session: IHTTPSession): Response {
        session.rejectUntrustedRequest()?.let { return it }
        val path = pathAfterToken(session.uri, PATH_PREFIX, token) ?: return notFoundResponse()
        return when {
            session.method == Method.GET && path.isEmpty() -> page()
            session.method == Method.POST && path == "upload" -> receive(session)
            else -> notFoundResponse()
        }
    }

    private fun page(): Response =
        newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", pageHtml()).apply {
            addHeader("Content-Security-Policy", PAGE_CSP)
        }

    private fun receive(session: IHTTPSession): Response {
        val length = session.declaredBodyLength() ?: return plain(Response.Status.LENGTH_REQUIRED, "length required")
        if (length > MAX_FILE_BYTES) return plain(Response.Status.PAYLOAD_TOO_LARGE, "too large")
        if (length + RESERVE_BYTES > freeBytes()) return plain(INSUFFICIENT_STORAGE, "full")
        val name = safeName(session.parameters["name"]?.singleOrNull().orEmpty())
        val sink = openSink(name) ?: return plain(Response.Status.INTERNAL_ERROR, "storage unavailable")
        try {
            sink.stream.use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                var left = length
                while (left > 0) {
                    val read = session.inputStream.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read <= 0) throw IOException("body ended early")
                    out.write(buffer, 0, read)
                    left -= read
                }
            }
            sink.finish()
        } catch (_: IOException) {
            sink.discard()
            return plain(Response.Status.BAD_REQUEST, "bad request")
        }
        onReceived(name, length, sink.uri)
        return plain(Response.Status.OK, "saved")
    }

    private class Sink(val uri: Uri, val stream: OutputStream, val finish: () -> Unit, val discard: () -> Unit)

    /** `Download/Nuvio AT` through MediaStore on Android 10+ (visible in file managers, no permission needed). */
    private fun openSink(name: String): Sink? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            val stream = resolver.openOutputStream(uri) ?: return@runCatching null
            Sink(
                uri = uri,
                stream = stream,
                finish = {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                },
                discard = { runCatching { resolver.delete(uri, null, null) } }
            )
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, FOLDER).apply { mkdirs() }
            val file = uniqueFile(dir, name)
            Sink(
                uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
                stream = FileOutputStream(file),
                finish = {}, discard = { runCatching { file.delete() } })
        }
    }.getOrNull()

    private fun uniqueFile(dir: File, name: String): File {
        var file = File(dir, name)
        var n = 1
        val stem = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        while (file.exists()) file = File(dir, "$stem ($n)$ext").also { n++ }
        return file
    }

    private fun freeBytes(): Long = runCatching { Environment.getExternalStorageDirectory().usableSpace }.getOrDefault(0L)

    private fun plain(status: Response.IStatus, body: String): Response =
        newFixedLengthResponse(status, MIME_PLAINTEXT, body)

    private object INSUFFICIENT_STORAGE : Response.IStatus {
        override fun getDescription(): String = "507 Insufficient Storage"
        override fun getRequestStatus(): Int = 507
    }

    companion object {
        /** First port tried; clear of the other phone-page servers (8080-8101, 8110). */
        const val DEFAULT_PORT = 8120
        const val FOLDER = "Nuvio AT"

        private const val PATH_PREFIX = "/f/"
        private const val MAX_FILE_BYTES = 8L * 1024 * 1024 * 1024
        private const val RESERVE_BYTES = 200L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024

        private const val PAGE_CSP =
            "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
                "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"

        /** A plain file name: no folders, no characters a file system refuses, never empty. */
        internal fun safeName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
                .filter { it.code >= 32 && it !in "\\/:*?\"<>|" }
                .trim().trim('.')
            return base.take(120).ifBlank { "file" }
        }

        fun startOnAvailablePort(
            context: Context,
            pageHtml: () -> String,
            onReceived: (name: String, bytes: Long, uri: Uri) -> Unit,
            startPort: Int = DEFAULT_PORT,
            maxAttempts: Int = 10
        ): FileTransferServer? = startOnFirstAvailablePort(startPort, maxAttempts) { port ->
            FileTransferServer(context.applicationContext, newSessionToken(), pageHtml, onReceived, port)
        }
    }
}
