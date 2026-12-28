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

    @Volatile
    var rich: Boolean = false
        private set

    fun load(context: Context) {
        rich = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY, false)
    }

    fun set(context: Context, value: Boolean) {
        rich = value
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, value).apply()
    }
}
