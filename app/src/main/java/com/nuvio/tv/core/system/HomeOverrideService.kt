package com.nuvio.tv.core.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.nuvio.tv.MainActivity

/**
 * Makes Nuvio AT the Home screen even when the TV's firmware insists on its own launcher. Android TV
 * will not let an app replace the stock launcher, so, like other launchers, this watches for the
 * stock launcher's Home screen coming to the front, and also catches the Home key so the stock launcher
 * never shows. It reads no screen content and no other keys; a long press on Home still opens the stock launcher.
 */
class HomeOverrideService : AccessibilityService() {
    /** The stock launcher's Home screens (package + activity), found from Android's own list of Home apps. */
    private var stock: List<ComponentName> = emptyList()
    private var lastRedirectAt = -REDIRECT_GAP_MS
    private var bypassUntil = 0L
    private var longPressHandled = false

    override fun onServiceConnected() {
        stock = findStockHomes(this)
        serviceInfo = serviceInfo.apply {
            if (stock.isEmpty()) {
                // Nothing to override: no events, no key filtering.
                eventTypes = 0
                flags = flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
            } else {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                // The system then only delivers window events from the stock launcher: less work for both sides.
                packageNames = stock.map { it.packageName }.distinct().toTypedArray()
                flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            }
        }
        // The service is restarted at boot: the TV may already be showing its own launcher by then.
        if (stock.isNotEmpty() && SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) redirect()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        // Only the launcher's Home screen itself, not its dialogs or overlays.
        if (stock.none { it.packageName == pkg && it.className == cls }) return
        if (SystemClock.elapsedRealtime() < maxOf(bypassUntil, exitBypassUntil)) return
        redirect()
    }

    /**
     * The Home key. A short press opens Nuvio AT without the stock launcher ever showing. A long press opens
     * the stock launcher on purpose (its quick panel, or a way out if anything here ever misbehaves) and
     * pauses the override for a few seconds.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME || stock.isEmpty()) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) longPressHandled = false
            if (event.isLongPress && !longPressHandled) {
                longPressHandled = true
                bypassUntil = SystemClock.elapsedRealtime() + BYPASS_MS
                runCatching {
                    startActivity(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                            .setComponent(stock.first())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        } else if (event.action == KeyEvent.ACTION_UP) {
            if (!longPressHandled && !event.isCanceled) redirect()
            longPressHandled = false
        }
        return true
    }

    private fun redirect() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRedirectAt < REDIRECT_GAP_MS) return
        lastRedirectAt = now
        runCatching {
            startActivity(
                // A real Home intent, so MainActivity treats it as a Home press and returns to the start screen.
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        /** Set by Exit: the override leaves the stock launcher alone until then, so leaving the app sticks. */
        @Volatile
        var exitBypassUntil = 0L

        fun bypassForExit() {
            exitBypassUntil = SystemClock.elapsedRealtime() + 10_000L
        }

        private const val REDIRECT_GAP_MS = 1_200L
        private const val BOOT_WINDOW_MS = 120_000L
        private const val BYPASS_MS = 4_000L

        /** The Home screens of every other app that can act as Home (the stock launcher and any the TV maker added). */
        fun findStockHomes(context: Context): List<ComponentName> {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            return context.packageManager
                .queryIntentActivities(home, PackageManager.MATCH_ALL)
                .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                .filter { it.packageName != context.packageName }
        }

        private const val PREFS = "home_override"

        /** Whether the person turned the override on, so it can be restored if Android switches it off. */
        fun wanted(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("wanted", false)

        fun setWanted(context: Context, value: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("wanted", value).apply()
        }

        private fun component(context: Context) = ComponentName(context, HomeOverrideService::class.java).flattenToString()

        fun isEnabled(context: Context): Boolean {
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return list?.split(':')?.any { it.equals(component(context), ignoreCase = true) } == true
        }

        /**
         * Turns the service on or off through the on-device ADB link (see [AdbLocal]); that also sidesteps
         * Android's "restricted setting" lock on sideloaded apps. Returns false when ADB is not available,
         * so the caller can open Accessibility settings instead.
         */
        fun setEnabled(context: Context, enabled: Boolean): Boolean {
            val me = component(context)
            val current = AdbLocal.exec(context, "settings get secure enabled_accessibility_services")
                ?.trim()?.takeIf { it != "null" }.orEmpty()
            val parts = current.split(':').filter { it.isNotBlank() && !it.equals(me, ignoreCase = true) }
            val next = if (enabled) parts + me else parts
            val value = next.joinToString(":")
            val set = if (value.isEmpty()) {
                "settings delete secure enabled_accessibility_services"
            } else {
                "settings put secure enabled_accessibility_services $value"
            }
            AdbLocal.exec(context, "$set; settings put secure accessibility_enabled ${if (value.isEmpty()) 0 else 1}")
                ?: return false
            return true
        }
    }
}
