package com.nuvio.tv.core.system

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import java.util.Locale

/**
 * What is using the TV's memory. Reads `dumpsys meminfo` directly when the app is allowed to, else
 * through [AdbLocal]. Without either, only the totals are known. Processes of one app are added up.
 * Reading and killing follow the approach of KC900/vesper-home's MemStats.java (MIT).
 */
object MemoryStats {
    data class App(val pkg: String, val label: String, val kb: Long, val system: Boolean, val self: Boolean)

    data class Stats(val totalKb: Long, val availKb: Long, val apps: List<App>, val detailAvailable: Boolean)

    private var cache: Stats? = null
    private var cacheAt = 0L
    private var viaAdb = false

    @Synchronized
    fun load(context: Context, force: Boolean = false): Stats {
        cache?.let { if (!force && System.currentTimeMillis() - cacheAt < 20_000) return it }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val byApp = LinkedHashMap<String, Long>()
        parse(runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("dumpsys", "meminfo"))
            p.inputStream.bufferedReader().readText().also { p.destroy() }
        }.getOrNull(), byApp)
        viaAdb = false
        if (byApp.isEmpty()) {
            viaAdb = true
            parse(AdbLocal.exec(context, "dumpsys meminfo"), byApp)
        }
        val pm = context.packageManager
        val apps = byApp.map { (pkg, kb) ->
            var label = pkg
            var system = true
            runCatching {
                val ai = pm.getApplicationInfo(pkg, 0)
                label = pm.getApplicationLabel(ai).toString()
                system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    pm.getLaunchIntentForPackage(pkg) == null &&
                    pm.getLeanbackLaunchIntentForPackage(pkg) == null
            }.onFailure { if (pkg == "system") label = "Android system" }
            App(pkg, label, kb, system, pkg == context.packageName)
        }.sortedByDescending { it.kb }
        return Stats(info.totalMem / 1024, info.availMem / 1024, apps, apps.isNotEmpty())
            .also { cache = it; cacheAt = System.currentTimeMillis() }
    }

    /** Closes background processes of apps in use by no one; never this app or Android itself. Returns KB freed. */
    fun freeUp(context: Context): Long {
        val before = load(context, force = true)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (a in before.apps) {
            if (a.self || '.' !in a.pkg || a.pkg == "android" || a.pkg.startsWith("com.android.systemui")) continue
            runCatching { am.killBackgroundProcesses(a.pkg) }
        }
        if (viaAdb) {
            val cmd = before.apps
                .filter { !it.self && !it.system && PACKAGE.matches(it.pkg) }
                .joinToString(";") { "am kill ${it.pkg}" }
            if (cmd.isNotEmpty()) AdbLocal.exec(context, cmd)
        }
        Thread.sleep(1200)
        val after = load(context, force = true)
        return maxOf(0L, after.availKb - before.availKb)
    }

    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    private fun parse(text: String?, into: MutableMap<String, Long>) {
        if (text == null) return
        var inside = false
        for (line in text.lineSequence()) {
            if (line.startsWith("Total PSS by process")) { inside = true; continue }
            if (!inside) continue
            val t = line.trim()
            if (t.isEmpty()) break
            val colon = t.indexOf("K: ")
            if (colon < 0) continue
            val kb = t.substring(0, colon).replace(",", "").trim().toLongOrNull() ?: continue
            var name = t.substring(colon + 3)
            name.indexOf(" (pid").let { if (it > 0) name = name.substring(0, it) }
            name.indexOf(':').let { if (it > 0) name = name.substring(0, it) }
            into[name] = (into[name] ?: 0L) + kb
        }
    }

    fun format(kb: Long): String =
        if (kb >= 1024 * 1024) String.format(Locale.US, "%.1f GB", kb / 1048576f) else "${kb / 1024} MB"
}
