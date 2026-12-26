package com.nuvio.tv.ui.screens.apps

import android.content.Context
import androidx.compose.runtime.compositionLocalOf

/** The apps the rail and the start screen show, after the person's order and hidden choices. */
internal class AppsState(
    val visible: List<InstalledApp>,
    val recent: List<InstalledApp>,
    val hiddenCount: Int,
    val controller: AppsController?
)

internal val LocalAppsState = compositionLocalOf { AppsState(emptyList(), emptyList(), 0, null) }

/** Order, hidden apps and recently opened apps, kept in a small private preferences file. */
internal class AppsController(context: Context, private val onChanged: () -> Unit) {
    private val sp = context.applicationContext.getSharedPreferences("app_rail", Context.MODE_PRIVATE)

    fun hidden(): Set<String> = sp.getStringSet(HIDDEN, emptySet()).orEmpty().toSet()
    fun order(): List<String> = list(ORDER)
    fun recent(): List<String> = list(RECENT)

    private fun list(key: String): List<String> =
        sp.getString(key, "").orEmpty().split('\n').filter { it.isNotEmpty() }

    private fun save(key: String, value: List<String>) {
        sp.edit().putString(key, value.joinToString("\n")).apply()
        onChanged()
    }

    /** Apps in the saved order first, any others after them by name. */
    fun arrange(all: List<InstalledApp>): List<InstalledApp> {
        val position = order().withIndex().associate { it.value to it.index }
        return all.sortedWith(
            compareBy<InstalledApp> { position[it.packageName] ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() }
        )
    }

    /** Moves [app] one place up (delta -1) or down (+1) among the [visible] apps. */
    fun move(app: InstalledApp, delta: Int, visible: List<InstalledApp>) {
        val packages = visible.map { it.packageName }.toMutableList()
        val from = packages.indexOf(app.packageName)
        val to = from + delta
        if (from < 0 || to !in packages.indices) return
        packages[from] = packages[to].also { packages[to] = packages[from] }
        save(ORDER, packages)
    }

    fun hide(app: InstalledApp) {
        sp.edit().putStringSet(HIDDEN, hidden() + app.packageName).apply()
        onChanged()
    }

    fun unhide(app: InstalledApp) {
        sp.edit().putStringSet(HIDDEN, hidden() - app.packageName).apply()
        onChanged()
    }

    fun showAll() {
        sp.edit().putStringSet(HIDDEN, emptySet()).apply()
        onChanged()
    }

    fun opened(app: InstalledApp) {
        save(RECENT, (listOf(app.packageName) + recent().filter { it != app.packageName }).take(MAX_RECENT))
    }

    private companion object {
        const val HIDDEN = "hidden"
        const val ORDER = "order"
        const val RECENT = "recent"
        const val MAX_RECENT = 10
    }
}
