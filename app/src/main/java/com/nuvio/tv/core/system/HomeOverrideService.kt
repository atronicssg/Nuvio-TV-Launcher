package com.nuvio.tv.core.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.nuvio.tv.MainActivity

/**
 * Makes Nuvio AT the Home screen even when the TV's firmware insists on its own launcher. Android TV
 * will not let an app replace the stock launcher, so, like other launchers, this watches for the
 * stock launcher's window coming to the front and opens Nuvio AT in its place. It only looks at which
 * window changed (no screen content, no typing), and does nothing while the stock launcher is not
 * the thing that appeared.
 */
class HomeOverrideService : AccessibilityService() {
    private var homePackages: Set<String> = emptySet()
    private var lastRedirectAt = 0L

    override fun onServiceConnected() {
        homePackages = findStockHomePackages(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in homePackages) return
        // Only the launcher's own screens; its dialogs and system overlays have other class names.
        val cls = event.className?.toString().orEmpty()
        if (cls.startsWith("android.") || cls.startsWith("androidx.")) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastRedirectAt < REDIRECT_GAP_MS) return
        lastRedirectAt = now
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val REDIRECT_GAP_MS = 1_500L

        /** Every other app that can act as Home (the stock launcher and any the TV maker added). */
        fun findStockHomePackages(context: Context): Set<String> {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            return context.packageManager
                .queryIntentActivities(home, PackageManager.MATCH_ALL)
                .map { it.activityInfo.packageName }
                .filter { it != context.packageName }
                .toSet()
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
