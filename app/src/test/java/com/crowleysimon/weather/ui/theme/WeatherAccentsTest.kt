package com.crowleysimon.weather.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.crowleysimon.weather.data.WeatherFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherAccentsTest {
    /** Roles that must stay byte-identical to the base scheme in every family. */
    private val neutralRoles: List<Pair<String, (ColorScheme) -> Color>> = listOf(
        "background" to { it.background },
        "onBackground" to { it.onBackground },
        "surface" to { it.surface },
        "onSurface" to { it.onSurface },
        "surfaceVariant" to { it.surfaceVariant },
        "onSurfaceVariant" to { it.onSurfaceVariant },
        "outline" to { it.outline },
        "outlineVariant" to { it.outlineVariant },
        "error" to { it.error },
        "onError" to { it.onError },
        "errorContainer" to { it.errorContainer },
        "onErrorContainer" to { it.onErrorContainer },
        "tertiary" to { it.tertiary },
        "onTertiary" to { it.onTertiary },
        "tertiaryContainer" to { it.tertiaryContainer },
        "onTertiaryContainer" to { it.onTertiaryContainer },
    )

    private fun contrast(a: Color, b: Color): Double {
        val hi = maxOf(a.luminance(), b.luminance()).toDouble()
        val lo = minOf(a.luminance(), b.luminance()).toDouble()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun fallback_matches_the_existing_scheme() {
        for (dark in listOf(false, true)) {
            val base = weatherColorScheme(dark)
            val scheme = weatherColorScheme(null, dark)
            assertEquals(base.primary, scheme.primary)
            assertEquals(base.onPrimary, scheme.onPrimary)
            assertEquals(base.primaryContainer, scheme.primaryContainer)
            assertEquals(base.onPrimaryContainer, scheme.onPrimaryContainer)
            assertEquals(base.inversePrimary, scheme.inversePrimary)
            assertEquals(base.secondary, scheme.secondary)
            assertEquals(base.onSecondary, scheme.onSecondary)
            assertEquals(base.secondaryContainer, scheme.secondaryContainer)
            assertEquals(base.onSecondaryContainer, scheme.onSecondaryContainer)
            assertEquals(base.surfaceTint, scheme.surfaceTint)
        }
    }

    @Test
    fun neutral_roles_are_identical_in_every_family() {
        val families = listOf<WeatherFamily?>(null) + WeatherFamily.entries
        for (dark in listOf(false, true)) {
            val base = weatherColorScheme(dark)
            for (family in families) {
                val scheme = weatherColorScheme(family, dark)
                neutralRoles.forEach { (name, role) ->
                    assertEquals("$family dark=$dark $name", role(base), role(scheme))
                }
            }
        }
    }

    @Test
    fun every_family_has_a_distinct_primary() {
        for (dark in listOf(false, true)) {
            val primaries = WeatherFamily.entries.map { weatherColorScheme(it, dark).primary }
            assertEquals(primaries.size, primaries.toSet().size)
        }
    }

    @Test
    fun every_family_and_brightness_meets_text_contrast() {
        val families = listOf<WeatherFamily?>(null) + WeatherFamily.entries
        for (family in families) {
            for (dark in listOf(false, true)) {
                val scheme = weatherColorScheme(family, dark)
                assertPair(family, dark, "primary on surface", scheme.primary, scheme.surface)
                assertPair(family, dark, "onPrimary on primary", scheme.onPrimary, scheme.primary)
                assertPair(
                    family, dark, "onPrimaryContainer on primaryContainer",
                    scheme.onPrimaryContainer, scheme.primaryContainer,
                )
                assertPair(family, dark, "secondary on surface", scheme.secondary, scheme.surface)
                assertPair(family, dark, "onSecondary on secondary", scheme.onSecondary, scheme.secondary)
                assertPair(
                    family, dark, "onSecondaryContainer on secondaryContainer",
                    scheme.onSecondaryContainer, scheme.secondaryContainer,
                )
            }
        }
    }

    private fun assertPair(family: WeatherFamily?, dark: Boolean, role: String, fg: Color, bg: Color) {
        val ratio = contrast(fg, bg)
        assertTrue("$family dark=$dark $role was $ratio:1", ratio >= 4.5)
    }
}
