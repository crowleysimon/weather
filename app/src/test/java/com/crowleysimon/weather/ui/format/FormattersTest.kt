package com.crowleysimon.weather.ui.format

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.R
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class FormattersTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val sydney = ZoneId.of("Australia/Sydney")
    private val perth = ZoneId.of("Australia/Perth")

    // Hand-derived epochs: 2026-09-21T00:00 Sydney = 1789912800000 (UTC+10);
    // 2026-09-21T00:00 Perth = 1789920000000 (UTC+8).
    private val sydneyMidnightMs = 1789912800000L
    private val sydney2000Ms = 1789984800000L
    private val perthMidnightMs = 1789920000000L

    @Test
    fun temperature_formats_one_decimal_or_dash() {
        composeRule.setContent {
            WeatherTheme {
                Text(Formatters.temperature(9.7) + "|" + Formatters.temperature(null))
            }
        }

        composeRule.onNodeWithText("9.7°|–").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun temperature_reads_its_format_from_string_resources() {
        composeRule.setContent {
            WeatherTheme { Text(Formatters.temperature(9.7)) }
        }

        // A hardcoded Locale.ENGLISH "%.1f°" still prints "9.7°" under the German
        // configuration; the comma proves the template came from strings.xml.
        composeRule.onNodeWithText("9,7°").assertExists()
    }

    @Test
    fun tempRange_rounds_to_whole_degrees() {
        composeRule.setContent {
            WeatherTheme {
                val hottest = Formatters.tempRange(8.2, 19.8)
                val noMin = Formatters.tempRange(null, 19.8)
                val noMax = Formatters.tempRange(19.8, null)
                val noEither = Formatters.tempRange(null, null)
                Text("$hottest|$noMin|$noMax|$noEither")
            }
        }

        composeRule.onNodeWithText("20°/8°|–|–|–").assertExists()
    }

    @Test
    fun windSpeed_rounds_to_whole_kmh() {
        composeRule.setContent {
            WeatherTheme {
                Text(Formatters.windSpeed(19.3) + "|" + Formatters.windSpeed(null))
            }
        }

        composeRule.onNodeWithText("19 km/h|–").assertExists()
    }

    @Test
    fun millimetres_formats_one_decimal() {
        composeRule.setContent {
            WeatherTheme {
                val small = Formatters.millimetres(0.9)
                val whole = Formatters.millimetres(12.0)
                val none = Formatters.millimetres(null)
                Text("$small|$whole|$none")
            }
        }

        composeRule.onNodeWithText("0.9 mm|12.0 mm|–").assertExists()
    }

    @Test
    fun compass_wraps_to_sixteen_points() {
        assertEquals(R.string.compass_n, Formatters.compassRes(0))
        assertEquals(R.string.compass_ne, Formatters.compassRes(45))
        assertEquals(R.string.compass_n, Formatters.compassRes(359))
        assertEquals(R.string.compass_s, Formatters.compassRes(180))
        assertEquals(R.string.compass_wsw, Formatters.compassRes(247))
    }

    @Test
    fun minutesSince_clamps_and_flags_never() {
        val now = 1_000_000_000L
        assertEquals(5, Formatters.minutesSince(now - 5 * 60_000L, now))
        assertEquals(0, Formatters.minutesSince(now + 60_000L, now))
        assertEquals(-1, Formatters.minutesSince(null, now))
    }

    @Test
    fun hourLabel_uses_the_given_zone_not_the_device() {
        assertEquals("8 pm", Formatters.hourLabel(sydney2000Ms, sydney))
        assertEquals("12 am", Formatters.hourLabel(sydneyMidnightMs, sydney))
        assertEquals("12 am", Formatters.hourLabel(perthMidnightMs, perth))
        assertEquals("2 am", Formatters.hourLabel(perthMidnightMs, sydney))
    }

    @Test
    fun dayLabel_renders_three_letter_day() {
        // 2026-09-21 is a Monday
        assertEquals("Mon", Formatters.dayLabel(sydneyMidnightMs, sydney))
    }

    @Test
    fun frameTime_renders_hour_and_minute_lowercase() {
        // epoch seconds: 8:00 pm Sydney + 10 minutes
        assertEquals("8:10 pm", Formatters.frameTime(sydney2000Ms / 1000 + 600, sydney))
    }
}
