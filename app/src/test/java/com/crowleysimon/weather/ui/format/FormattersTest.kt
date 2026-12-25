package com.crowleysimon.weather.ui.format

import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.robots.screens.FormattersRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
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
    val composeRule = ScreenTestHarness()

    private val formatters = FormattersRobot(composeRule)
    private val sydney = ZoneId.of("Australia/Sydney")
    private val perth = ZoneId.of("Australia/Perth")

    // Hand-derived epochs: 2026-09-21T00:00 Sydney = 1789912800000 (UTC+10);
    // 2026-09-21T00:00 Perth = 1789920000000 (UTC+8).
    private val sydneyMidnightMs = 1789912800000L
    private val sydney2000Ms = 1789984800000L
    private val perthMidnightMs = 1789920000000L

    @Test
    fun temperature_formats_one_decimal_or_dash() {
        formatters.showTemperatureWithMissing(9.7)

        formatters.assertRenderedText("9.7°|–")
    }

    @Test
    @Config(qualifiers = "de")
    fun temperature_reads_its_format_from_string_resources() {
        formatters.showTemperature(9.7)

        // A hardcoded Locale.ENGLISH "%.1f°" still prints "9.7°" under the German
        // configuration; the comma proves the template came from strings.xml.
        formatters.assertRenderedText("9,7°")
    }

    @Test
    fun tempRange_rounds_to_whole_degrees() {
        formatters.showTemperatureRangeVariants(8.2, 19.8)

        formatters.assertRenderedText("20°/8°|–|–|–")
    }

    @Test
    fun windSpeed_rounds_to_whole_kmh() {
        formatters.showWindSpeedWithMissing(19.3)

        formatters.assertRenderedText("19 km/h|–")
    }

    @Test
    fun millimetres_formats_one_decimal() {
        formatters.showMillimetresVariants(0.9, 12.0)

        formatters.assertRenderedText("0.9 mm|12.0 mm|–")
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
