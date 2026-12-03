package com.crowleysimon.weather.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme
import com.crowleysimon.weather.data.WeatherFamily

val WeatherAccent = FamilyAccent(
    lightPrimary = Color(0xFF0273B5),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFD3EEFC),
    lightOnPrimaryContainer = Color(0xFF002F4C),
    darkPrimary = Color(0xFF6FD3FF),
    darkOnPrimary = Color(0xFF002638),
    darkPrimaryContainer = Color(0xFF0E3B52),
    darkOnPrimaryContainer = Color(0xFFC2ECFF),
)

@Composable
fun WeatherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    family: WeatherFamily? = null,
    content: @Composable () -> Unit,
) {
    FamilyTheme(
        accent = WeatherAccent,
        darkTheme = darkTheme,
        colorSchemeOverride = { base -> applyWeatherRoles(base, family, darkTheme) },
        content = content,
    )
}
