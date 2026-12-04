package com.nuvio.tv.domain.model

/** Every theme, A-Tronics first. Supporter gating is gone (Spec 31 S6): all themes unlock locally. */
val selectableAppThemes: List<AppTheme> =
    listOf(AppTheme.ATRONICS) + AppTheme.entries.filterNot { it == AppTheme.ATRONICS }

/** No stored (or an unknown stored) theme reads A-Tronics. */
fun resolveAppTheme(selectedTheme: AppTheme?): AppTheme = selectedTheme ?: AppTheme.ATRONICS
