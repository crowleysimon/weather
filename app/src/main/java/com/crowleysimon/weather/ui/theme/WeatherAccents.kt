package com.crowleysimon.weather.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.familyDarkColorScheme
import com.crowleysimon.family.ui.theme.familyLightColorScheme
import com.crowleysimon.weather.data.WeatherFamily

/**
 * The ten roles weather recolours per active condition. Neutrals, text, outlines,
 * error and the fixed amber tertiary stay in the base scheme (never colour alone, §1).
 */
data class WeatherAccents(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val inversePrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val surfaceTint: Color,
)

private val ClearLight = WeatherAccents(
    primary = Color(0xFF9A6500), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE4A8), onPrimaryContainer = Color(0xFF2E1F00),
    inversePrimary = Color(0xFFF5C542), secondary = Color(0xFF7A5600),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFF6E3A4),
    onSecondaryContainer = Color(0xFF241A00), surfaceTint = Color(0xFF9A6500),
)
private val ClearDark = WeatherAccents(
    primary = Color(0xFFF5C542), onPrimary = Color(0xFF3F2E00),
    primaryContainer = Color(0xFF5C4600), onPrimaryContainer = Color(0xFFFFE8A3),
    inversePrimary = Color(0xFF9A6500), secondary = Color(0xFFD9C078),
    onSecondary = Color(0xFF3A2F0A), secondaryContainer = Color(0xFF524413),
    onSecondaryContainer = Color(0xFFF5E7B8), surfaceTint = Color(0xFFF5C542),
)

private val CloudyLight = WeatherAccents(
    primary = Color(0xFF4B5D74), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3F5), onPrimaryContainer = Color(0xFF0D1D2E),
    inversePrimary = Color(0xFFB7C8E0), secondary = Color(0xFF58616E),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFDCE2EA),
    onSecondaryContainer = Color(0xFF151C24), surfaceTint = Color(0xFF4B5D74),
)
private val CloudyDark = WeatherAccents(
    primary = Color(0xFFB7C8E0), onPrimary = Color(0xFF20314A),
    primaryContainer = Color(0xFF374A61), onPrimaryContainer = Color(0xFFD6E3F5),
    inversePrimary = Color(0xFF4B5D74), secondary = Color(0xFFB9C3CF),
    onSecondary = Color(0xFF232C36), secondaryContainer = Color(0xFF3E4854),
    onSecondaryContainer = Color(0xFFDCE2EA), surfaceTint = Color(0xFFB7C8E0),
)

private val RainLight = WeatherAccents(
    primary = Color(0xFF14618F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCBE6FF), onPrimaryContainer = Color(0xFF001E31),
    inversePrimary = Color(0xFF8ECFFC), secondary = Color(0xFF3F6377),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFC2E7FD),
    onSecondaryContainer = Color(0xFF001E2C), surfaceTint = Color(0xFF14618F),
)
private val RainDark = WeatherAccents(
    primary = Color(0xFF8ECFFC), onPrimary = Color(0xFF003354),
    primaryContainer = Color(0xFF004B77), onPrimaryContainer = Color(0xFFCBE6FF),
    inversePrimary = Color(0xFF14618F), secondary = Color(0xFFA1CDE0),
    onSecondary = Color(0xFF0E3446), secondaryContainer = Color(0xFF274C5F),
    onSecondaryContainer = Color(0xFFC2E7FD), surfaceTint = Color(0xFF8ECFFC),
)

private val StormLight = WeatherAccents(
    primary = Color(0xFF6A4BAD), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9DDFF), onPrimaryContainer = Color(0xFF21005D),
    inversePrimary = Color(0xFFCEBDFF), secondary = Color(0xFF66587D),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFEBDCFF),
    onSecondaryContainer = Color(0xFF211533), surfaceTint = Color(0xFF6A4BAD),
)
private val StormDark = WeatherAccents(
    primary = Color(0xFFCEBDFF), onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFE9DDFF),
    inversePrimary = Color(0xFF6A4BAD), secondary = Color(0xFFCFC0E8),
    onSecondary = Color(0xFF362A48), secondaryContainer = Color(0xFF4D4160),
    onSecondaryContainer = Color(0xFFEBDCFF), surfaceTint = Color(0xFFCEBDFF),
)

private val SnowLight = WeatherAccents(
    primary = Color(0xFF0F6E86), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8EBF8), onPrimaryContainer = Color(0xFF001F28),
    inversePrimary = Color(0xFF7FD8EC), secondary = Color(0xFF42656E),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFC4E9F1),
    onSecondaryContainer = Color(0xFF041F26), surfaceTint = Color(0xFF0F6E86),
)
private val SnowDark = WeatherAccents(
    primary = Color(0xFF7FD8EC), onPrimary = Color(0xFF003641),
    primaryContainer = Color(0xFF00505F), onPrimaryContainer = Color(0xFFB8EBF8),
    inversePrimary = Color(0xFF0F6E86), secondary = Color(0xFFA9CDD5),
    onSecondary = Color(0xFF113840), secondaryContainer = Color(0xFF2A4F57),
    onSecondaryContainer = Color(0xFFC4E9F1), surfaceTint = Color(0xFF7FD8EC),
)

private val FogLight = WeatherAccents(
    primary = Color(0xFF4F5B4E), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE5D9), onPrimaryContainer = Color(0xFF101510),
    inversePrimary = Color(0xFFC3CDBF), secondary = Color(0xFF5D665C),
    onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFDEE4DB),
    onSecondaryContainer = Color(0xFF151C15), surfaceTint = Color(0xFF4F5B4E),
)
private val FogDark = WeatherAccents(
    primary = Color(0xFFC3CDBF), onPrimary = Color(0xFF2E372C),
    primaryContainer = Color(0xFF454F43), onPrimaryContainer = Color(0xFFDFE9DB),
    inversePrimary = Color(0xFF4F5B4E), secondary = Color(0xFFC4CBC1),
    onSecondary = Color(0xFF2F372E), secondaryContainer = Color(0xFF454D43),
    onSecondaryContainer = Color(0xFFE0E6DD), surfaceTint = Color(0xFFC3CDBF),
)

private fun accentsFor(family: WeatherFamily, darkTheme: Boolean): WeatherAccents = when (family) {
    WeatherFamily.CLEAR -> if (darkTheme) ClearDark else ClearLight
    WeatherFamily.CLOUDY -> if (darkTheme) CloudyDark else CloudyLight
    WeatherFamily.RAIN -> if (darkTheme) RainDark else RainLight
    WeatherFamily.STORM -> if (darkTheme) StormDark else StormLight
    WeatherFamily.SNOW -> if (darkTheme) SnowDark else SnowLight
    WeatherFamily.FOG -> if (darkTheme) FogDark else FogLight
}

/**
 * Layers Weather's fixed amber tertiary (rain-day highlights, paired with mm text)
 * and optional per-condition accent onto the shared neutral family scheme.
 */
internal fun applyWeatherRoles(
    base: ColorScheme,
    family: WeatherFamily?,
    darkTheme: Boolean,
): ColorScheme {
    val withTertiary = if (darkTheme) {
        base.copy(
            tertiary = Color(0xFFF5BD6B),
            onTertiary = Color(0xFF452B00),
            tertiaryContainer = Color(0xFF633F00),
            onTertiaryContainer = Color(0xFFFFDDB4),
        )
    } else {
        base.copy(
            tertiary = Color(0xFF7C5800),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFDDB4),
            onTertiaryContainer = Color(0xFF281800),
        )
    }
    if (family == null) return withTertiary
    val accents = accentsFor(family, darkTheme)
    return withTertiary.copy(
        primary = accents.primary,
        onPrimary = accents.onPrimary,
        primaryContainer = accents.primaryContainer,
        onPrimaryContainer = accents.onPrimaryContainer,
        inversePrimary = accents.inversePrimary,
        secondary = accents.secondary,
        onSecondary = accents.onSecondary,
        secondaryContainer = accents.secondaryContainer,
        onSecondaryContainer = accents.onSecondaryContainer,
        surfaceTint = accents.surfaceTint,
    )
}

internal fun weatherFamilyAccent(family: WeatherFamily?): FamilyAccent {
    if (family == null) return WeatherAccent
    val light = accentsFor(family, darkTheme = false)
    val dark = accentsFor(family, darkTheme = true)
    return FamilyAccent(
        lightPrimary = light.primary,
        lightOnPrimary = light.onPrimary,
        lightPrimaryContainer = light.primaryContainer,
        lightOnPrimaryContainer = light.onPrimaryContainer,
        darkPrimary = dark.primary,
        darkOnPrimary = dark.onPrimary,
        darkPrimaryContainer = dark.primaryContainer,
        darkOnPrimaryContainer = dark.onPrimaryContainer,
    )
}

fun weatherColorScheme(darkTheme: Boolean): ColorScheme =
    weatherColorScheme(family = null, darkTheme = darkTheme)

/** The neutral family base scheme with weather accents copied over it. */
fun weatherColorScheme(family: WeatherFamily?, darkTheme: Boolean): ColorScheme {
    val base = if (darkTheme) {
        familyDarkColorScheme(WeatherAccent)
    } else {
        familyLightColorScheme(WeatherAccent)
    }
    return applyWeatherRoles(base, family, darkTheme)
}
