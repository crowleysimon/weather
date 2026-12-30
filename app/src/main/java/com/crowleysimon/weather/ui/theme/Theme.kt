package com.crowleysimon.weather.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme
import com.crowleysimon.weather.data.WeatherFamily

val WeatherAccent = FamilyAccent(
    lightPrimary = Color(0xFF1565C0),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFE7F2FD),
    lightOnPrimaryContainer = Color(0xFF072852),
    darkPrimary = Color(0xFF5EAAFF),
    darkOnPrimary = Color(0xFF051426),
    darkPrimaryContainer = Color(0xFF102136),
    darkOnPrimaryContainer = Color(0xFFCFE6FF),
)

@Composable
fun WeatherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    family: WeatherFamily? = null,
    content: @Composable () -> Unit,
) {
    FamilyTheme(
        accent = weatherFamilyAccent(family),
        darkTheme = darkTheme,
        colorSchemeOverride = { base -> applyWeatherRoles(base, family, darkTheme) },
        content = content,
    )
}
