package com.nuvio.tv.ui.theme

import android.content.Context

/**
 * Lean (default) or Rich visual effects. Lean is the low-power look for a 2 GB TV: no transitions,
 * focus zoom or glow. Rich brings them back: screen fades, a small zoom and glow on the focused
 * card. Read when screens compose, so a change shows on the next screen opened.
 */
object NuvioEffects {
    private const val FILE = "nuvio_effects"
    private const val KEY = "rich"
    private const val ICON_TABS_KEY = "icon_tabs"

    @Volatile
    var rich: Boolean = false
        private set

    /** Top bar tabs as icons, the label showing only on the focused one. */
    @Volatile
    var iconTabs: Boolean = true
        private set

    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        rich = prefs.getBoolean(KEY, false)
        iconTabs = prefs.getBoolean(ICON_TABS_KEY, true)
    }

    fun setIconTabs(context: Context, value: Boolean) {
        iconTabs = value
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(ICON_TABS_KEY, value).apply()
    }

    fun set(context: Context, value: Boolean) {
        rich = value
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, value).apply()
    }
}
