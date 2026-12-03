package com.crowleysimon.weather.settings

import com.crowleysimon.family.ui.prefs.FamilyThemeMode

/** Which colour scheme the app uses; [SYSTEM] follows the device day/night setting. */
enum class ThemeChoice {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    fun isDark(systemInDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemInDark
        LIGHT -> false
        DARK -> true
    }
}

fun FamilyThemeMode.toLocal(): ThemeChoice = when (this) {
    FamilyThemeMode.SYSTEM -> ThemeChoice.SYSTEM
    FamilyThemeMode.LIGHT -> ThemeChoice.LIGHT
    FamilyThemeMode.DARK -> ThemeChoice.DARK
}
