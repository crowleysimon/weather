package com.crowleysimon.weather

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.core.view.WindowCompat
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherFamily
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.liveSampleForecast
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.ui.theme.weatherColorScheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S12 and N80: the theme choice and the weather-family accent, read out of the real
 * activity's own pixels.
 *
 * Both rows were unit-only because a palette function cannot show that the app
 * *used* it. The proof here is a NATIVE-graphics capture of the running window: the
 * window's surface for S12 and the focused row's 2 dp border — `colorScheme.primary`
 * in `FocusableRow` — for N80. `weatherColorScheme` stays the expected-value oracle,
 * so the integration claim is the join: the activity's composition really painted
 * the colour the pure function says it should.
 *
 * S12 runs on a dark device (`-night`) with explicitly stored choices, so the cause
 * is the setting, never the ambient uiMode: Light must flip a dark device to the
 * light surface and Dark must flip it back. N80 then changes the current row's WMO
 * family through the real repository and reads the border again, including the
 * indigo fallback with no current row.
 *
 * What stays on the device checklist (N80 keeps its `harness-limited` flag): how the
 * palette *looks* on a real panel — contrast, banding, the device's own colour
 * rendition — none of which a JVM capture can own.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var forecastDao: ForecastDao

    @Inject
    lateinit var settings: SettingsStore

    /** The graph's clock; pinned so the seed is anchored, not read off the wall. */
    @Inject
    lateinit var clock: MutableTestClock

    private val homeFirstRow = "1 Today"

    @Before
    fun setUp() {
        hiltRule.inject()
        clock.set(SAMPLE_SEED_INSTANT)
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!, clock)
        }
        await("9.7°")
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun lightStatusIcons(): Boolean {
        val activity = composeRule.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightStatusBars
    }

    /**
     * The colour of the app's surface, read from the window's top corners — the
     * `Surface` band above the header, which nothing else paints. The two corners
     * must agree: a disagreement means the sample is not the background and the
     * test would be looking at the wrong thing. (The bottom corners are the
     * `HintBar`'s `surfaceContainerHigh`, deliberately not sampled.)
     */
    private fun topWindowCorners(): Color {
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val corners = listOf(pixels[0, 0], pixels[pixels.width - 1, 0])
        assertEquals("the window's top corners must paint one surface", 1, corners.toSet().size)
        return corners.first()
    }

    /** The focused row's outermost stroke, or null while the border is not painted. */
    private fun borderColour(): Color? {
        val pixels = composeRule.onNodeWithText(homeFirstRow).captureToImage().toPixelMap()
        val fill = pixels[pixels.width / 2, pixels.height / 2]
        return findBorderLine(pixels, fill)
    }

    /** Waits for the animated border to settle on [expected] and returns it. */
    private fun awaitBorder(expected: Color): Color {
        composeRule.waitUntil(
            conditionDescription = "the focused row's border must paint $expected",
            timeoutMillis = 10_000,
        ) { borderColour() == expected }
        return borderColour()!!
    }

    /**
     * The row's outermost stroke, if it has one: a horizontal line — uniform across
     * the central half of the width — whose colour is not the row's own fill. The
     * capture's bounds are the row's border box, so a 2 dp stroke at the edge shows
     * up in one of the first rows; a border that is not painted (or not settled)
     * returns null. Same detector as `FocusAppearanceFlowTest`.
     */
    private fun findBorderLine(pixels: PixelMap, fill: Color): Color? {
        for (y in 0 until minOf(12, pixels.height)) {
            val colours = ((pixels.width / 4) until (pixels.width * 3 / 4)).map { x -> pixels[x, y] }
            val first = colours.first()
            if (first != fill && colours.all { it == first }) return first
        }
        return null
    }

    /** The live seed's window with its current code moved into the RAIN family. */
    private fun rainForecast(zone: String) =
        liveSampleForecast(zone, temperatureC = 12.3, clock = clock).let { payload ->
            payload.copy(current = payload.current!!.copy(weatherCode = 61))
        }

    // -------------------------------------------------------------------- S12

    /**
     * S12, on a dark device. The sanity capture first: NATIVE graphics must really
     * rasterize the dark surface, because legacy graphics returns a transparent
     * image and every comparison below would pass against nothing. Then the stored
     * choice drives the window both ways; the status-bar flag is the app's own
     * apply signal (same `SideEffect` as the theme), and the assertion is the
     * window's pixels.
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp-night")
    fun the_stored_choice_repaints_the_app_even_against_the_device_mode() {
        assertEquals(
            "the sanity capture must paint the real device-dark surface",
            weatherColorScheme(darkTheme = true).surface,
            topWindowCorners(),
        )

        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }
        composeRule.waitUntil(timeoutMillis = 10_000) { lightStatusIcons() }
        val light = topWindowCorners()
        assertEquals(
            "Theme: Light must repaint the window's surface on a dark device",
            weatherColorScheme(darkTheme = false).surface,
            light,
        )

        runBlocking { settings.setThemeChoice(ThemeChoice.DARK) }
        composeRule.waitUntil(timeoutMillis = 10_000) { !lightStatusIcons() }
        val dark = topWindowCorners()
        assertEquals(
            "Theme: Dark must repaint the window's surface",
            weatherColorScheme(darkTheme = true).surface,
            dark,
        )

        assertTrue(
            "every channel must follow the choice: light=$light dark=$dark",
            light.red > dark.red && light.green > dark.green && light.blue > dark.blue,
        )
    }

    // -------------------------------------------------------------------- N80

    /**
     * N80. The focused row's border is `colorScheme.primary`, so it is the family
     * accent made visible. The seeded current row is WMO 3 (CLOUDY); rewriting it
     * as WMO 61 (RAIN) through the real repository must repaint the border, and
     * deleting it must fall back to indigo. Every sampled colour is compared with
     * the exact `weatherColorScheme` value for that family.
     */
    @Test
    fun the_focused_rows_border_paints_the_active_familys_accent() {
        // The class' device is light; store the choice anyway so the expected
        // palette is the app's, not the harness's.
        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }
        composeRule.waitUntil(timeoutMillis = 10_000) { lightStatusIcons() }

        val cloudy = weatherColorScheme(WeatherFamily.CLOUDY, darkTheme = false).primary
        assertEquals("a focused row must paint the cloudy accent", cloudy, awaitBorder(cloudy))

        val location = runBlocking { locations.allActive().single() }
        runBlocking { forecasts.save(location, rainForecast(location.timezone)) }
        await("12.3°")
        val rain = weatherColorScheme(WeatherFamily.RAIN, darkTheme = false).primary
        assertEquals(
            "a family change on the live screen must repaint the accent",
            rain,
            awaitBorder(rain),
        )

        runBlocking { forecastDao.deleteForecastFor(location.id) }
        await("No forecast yet")
        val fallback = weatherColorScheme(family = null, darkTheme = false).primary
        assertEquals(
            "the indigo fallback must paint when there is no current row",
            fallback,
            awaitBorder(fallback),
        )
    }
}
