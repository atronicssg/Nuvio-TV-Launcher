package com.nuvio.tv.core.system

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * "Speed up": fully compiles the app ahead of time (`pm compile -m speed -f`), which a sideloaded
 * APK never gets from the Play Store. Updates throw the compiled code away, so after a first
 * successful run it repeats itself once per new version while the on-device ADB link is open.
 *
 * Idea and command from Blorp-blorp/nuvio-boost (MIT); here it runs over [AdbLocal] on the TV
 * instead of from a PC. The compile is started detached, because on a slow TV it can take
 * several minutes and a shell that is closed with it would stop it.
 */
object AppOptimizer {
    private const val PREFS = "at_optimizer"
    private const val KEY_AUTO = "auto"
    private const val KEY_VERSION = "compiled_version"

    /** Compile state as the package manager reports it, e.g. "speed", "verify", "speed-profile". */
    fun status(context: Context): String? {
        val out = AdbLocal.exec(context, "dumpsys package ${context.packageName} | grep -m1 'status='") ?: return null
        return Regex("\\[status=([^\\]]+)\\]").find(out)?.groupValues?.get(1)
    }

    /** Starts the compile in the background; false when the ADB link is closed or refused. */
    fun start(context: Context): Boolean {
        val pkg = context.packageName
        if (!Regex("[A-Za-z][A-Za-z0-9_.]+").matches(pkg)) return false
        val out = AdbLocal.exec(context, "(nohup pm compile -m speed -f $pkg >/dev/null 2>&1 &); echo started")
        if (out == null || "started" !in out) return false
        prefs(context).edit().putBoolean(KEY_AUTO, true).putLong(KEY_VERSION, versionCode(context)).apply()
        return true
    }

    /** Once the user has run it, repeat after each update (the new version has no compiled code). */
    fun autoStartIfNeeded(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_AUTO, false)) return
        if (p.getLong(KEY_VERSION, -1L) == versionCode(context)) return
        start(context)
    }

    fun isCompiled(status: String?): Boolean = status == "speed" || status == "everything"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    private fun versionCode(context: Context): Long =
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        } catch (_: PackageManager.NameNotFoundException) {
            -1L
        }
}
