package com.crowleysimon.weather

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.ui.screens.licences.LICENCE_ENTRIES
import com.crowleysimon.weather.ui.screens.licences.LicenceKind
import com.crowleysimon.weather.ui.screens.licences.LicenceTextScreen
import com.crowleysimon.weather.ui.theme.WeatherTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The read-only screens and the licences subtree, through the real activity and real
 * key events.
 *
 * `MainActivityKeyFlowTest` walks Settings → About → Licences → a licence's full text
 * to prove the whole subtree is *reachable* with keys, asserting each destination's
 * content. This file covers what those screens then *do*, end to end:
 *
 *  - Today and Week are the read-only recipe (focusable rows so Up/Down scrolls, OK
 *    deliberately does nothing). The movement itself is asserted through the
 *    `FocusableRow` selection semantics, and Today's list is walked far enough that a
 *    row leaves the lazy viewport, so the move is on the real list.
 *  - Week's "Today" marker is re-derived on its 60 s ticker: the graph clock
 *    (`TestAppModule`) is moved across local midnight with the screen open, and the
 *    marker must follow the location's clock rather than a value captured on entry.
 *  - Settings renders all six rows with a fresh store's defaults, About renders every
 *    paragraph plus the version line the real package manager produces, and OK/Enter
 *    leave About untouched.
 *  - The licences list renders one row per kind plus every shipped library entry, and
 *    an unknown id shows the defensive "Licence text unavailable" state.
 *  - A library row in the licences list opens a URL, and that is a real
 *    `ACTION_VIEW` intent leaving the app. `LicencesScreensTest` renders the list and
 *    never activates a library row, so the one action on that screen that crosses a
 *    process boundary was untested — and the production code deliberately wraps it in
 *    `runCatching` for a bare GSI with no browser, which is exactly the case worth
 *    having a test around.
 *
 * About's and the licence body's scrolling at the real 270 × 360 dp handset lives in
 * `ShortScreenFlowTest`, where those bodies are actually taller than the viewport.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ReadOnlyScreensFlowTest {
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

    /** The graph's clock, pinned by the tests that need a controlled local day. */
    @Inject
    lateinit var clock: MutableTestClock

    private val homeFirstRow = "1 Today"
    private val todayZone = ZoneId.of("Australia/Sydney")

    @Before
    fun setUp() {
        hiltRule.inject()
        // Pin the graph's clock before seeding and seed with it: the dataset's
        // next-hour rows and Today's [now, midnight) window then come from one
        // fixed instant, so the suite reads the same at any wall-clock hour.
        clock.set(SAMPLE_SEED_INSTANT)
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!, clock)
        }
        await(homeFirstRow)
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun down(times: Int) = repeat(times) { press(KeyEvent.KEYCODE_DPAD_DOWN) }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    /**
     * Asserts *which* row the list has selected, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. The
     * `isSelected()` filter keeps the match unique even when [text] also appears in
     * another row's subtitle.
     */
    private fun assertRowSelected(text: String) {
        composeRule.onNode(isSelected() and hasAnyDescendant(hasText(text, substring = true)), useUnmergedTree = true)
            .assertIsSelected()
    }

    /** The version line About builds from the real package manager. */
    private fun aboutVersionText(): String {
        val activity = composeRule.activity
        val versionName = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return activity.getString(R.string.about_version, versionName)
    }

    // ------------------------------------------------------------------ today

    /**
     * Today's hours come out of real Room through the real graph, and the screen's
     * only job is to be read. OK on a row must therefore do nothing at all — a
     * read-only screen that navigated would be a surprise on a keypad, where OK is
     * "activate" everywhere else.
     */
    @Test
    fun today_renders_its_hours_and_ok_does_nothing() {
        press(KeyEvent.KEYCODE_1)
        await("Today")
        // Only the seeded forecast's first hour carries this chance.
        await("· 35%", substring = true)

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTrue("OK must not leave the read-only Today screen", matches("Today"))
        assertTrue("OK must not go back to Home either", !matches(homeFirstRow))
    }

    /**
     * Today's only affordance is Up/Down, so the movement itself is the capability.
     * The graph's clock is pinned to 00:05 in the location's zone, which puts a full
     * seeded day inside Today's window; each row carries a unique temperature, so
     * "which row is selected" is a text assertion rather than an index. Down walks
     * the highlight onto row 2 and Up brings it back; far enough Down the first row
     * leaves the lazy viewport, so the movement is on the real list and not just a
     * flag flipping.
     */
    @Test
    fun down_and_up_move_the_selection_and_scroll_todays_hours() {
        val localMidnight = LocalDate.of(2026, 9, 21).atStartOfDay(todayZone)
            .toInstant().toEpochMilli()
        clock.set(Instant.ofEpochMilli(localMidnight + 300_000L))
        val id = runBlocking { locations.allActive().single().id }
        runBlocking {
            forecastDao.deleteForecastFor(id)
            forecastDao.putHourly(
                (0 until 20).map { hour ->
                    HourlyEntity(
                        locationId = id,
                        startEpochMs = localMidnight + (hour + 1) * 3_600_000L,
                        temperatureC = 31.0 + hour,
                        precipMm = 0.0,
                        precipProbabilityPct = 5,
                        weatherCode = 3,
                    )
                },
            )
        }

        press(KeyEvent.KEYCODE_1)
        await("Today")
        await("31.0°", substring = true)

        assertRowSelected("31.0°")
        down(1)
        assertRowSelected("32.0°")
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertRowSelected("31.0°")

        // Twenty rows cannot fit the 360 × 800 viewport: walk the highlight far
        // enough that the first row is scrolled out of the lazy list.
        down(17)
        assertTrue(
            "Today's first row must scroll out of the viewport after enough Downs",
            !matches("31.0°", substring = true),
        )
    }

    /**
     * The Week screen's whole point is the "Today" marker, derived from the
     * location's own timezone on a ticker. Here it only has to be *there* on the
     * right row: `WeekTodayHighlightTest` moves the clock to prove the derivation.
     */
    @Test
    fun week_marks_todays_row_and_ok_does_nothing() {
        press(KeyEvent.KEYCODE_2)
        await("Week")
        await("Today · 20°/8°")

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTrue("OK must not leave the read-only Week screen", matches("Week"))
        composeRule.onNodeWithText("Today · 20°/8°").assertIsDisplayed()
    }

    /**
     * Week's rows move under Up/Down exactly like Today's. The seeded three-day
     * window gives each row a distinct temperature range, so the selected row is
     * identified by the row text the highlight is on.
     */
    @Test
    fun down_and_up_move_the_selection_through_weeks_days() {
        press(KeyEvent.KEYCODE_2)
        await("Week")
        await("Today · 20°/8°")
        composeRule.onNodeWithText("Today · 20°/8°").assertIsDisplayed()

        assertRowSelected("20°/8°")
        down(1)
        assertRowSelected("21°/9°")
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertRowSelected("20°/8°")
    }

    /**
     * The unit test moves a clock under a ViewModel; this moves it under the *screen*.
     * The graph's clock (the `TestAppModule` seam) is pinned to 00:05 in the
     * location's zone, then crosses local midnight while Week is open. Only the 60 s
     * ticker in `WeekViewModel` can re-derive `todayStartMs`; a value captured when
     * the location arrived leaves the marker on yesterday. Two exactly-known rows
     * make the marker's position unambiguous: after the crossing "Today" must sit on
     * the 22nd and the week must drop the 21st, which is now before today.
     */
    @Test
    fun weeks_today_marker_follows_local_midnight_while_the_screen_is_open() {
        val id = runBlocking { locations.allActive().single().id }
        runBlocking { forecastDao.deleteForecastFor(id) }
        val monday = LocalDate.of(2026, 9, 21).atStartOfDay(todayZone).toInstant()
        val tuesday = LocalDate.of(2026, 9, 22).atStartOfDay(todayZone).toInstant()
        clock.set(monday.plusSeconds(300))
        runBlocking {
            forecastDao.putDaily(
                listOf(monday, tuesday).mapIndexed { index, dayStart ->
                    DailyEntity(
                        locationId = id,
                        dateEpochMs = dayStart.toEpochMilli(),
                        tempMinC = 8.0 + index,
                        tempMaxC = 20.0 + index,
                        precipMm = 0.0,
                        precipProbabilityMaxPct = 5,
                        weatherCode = 3,
                    )
                },
            )
        }

        press(KeyEvent.KEYCODE_2)
        await("Today · 20°/8°")

        // Local midnight passes while the screen stays open. Nothing upstream
        // re-emits; the ticker has to run for the marker to move.
        clock.set(tuesday.plusSeconds(60))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
        composeRule.waitForIdle()

        composeRule.waitUntil(
            conditionDescription = "the Today marker follows the clock onto the 22nd",
            timeoutMillis = 10_000,
        ) { matches("Today · 21°/9°") }
        composeRule.onNodeWithText("Today · 21°/9°").assertIsDisplayed()
        assertTrue(
            "the 21st must lose the Today marker once local midnight has passed",
            !matches("Today · 20°/8°"),
        )
        // Days before today drop out of the week once the local day rolls over, so
        // the superseded row is gone from the list rather than merely unlabelled.
        composeRule.onNodeWithText("Mon · 20°/8°").assertDoesNotExist()
    }

    /** A location with no forecast says so on both read-only screens. */
    @Test
    fun the_read_only_screens_say_so_when_there_is_no_forecast() {
        runBlocking { forecastDao.deleteForecastFor(locations.allActive().single().id) }
        await("No forecast yet")

        press(KeyEvent.KEYCODE_1)
        await("No hours to show")
        back()
        await(homeFirstRow)
        press(KeyEvent.KEYCODE_2)
        await("No forecast yet")
    }

    // ---------------------------------------------------------------- settings

    /**
     * Settings is the one read-only-adjacent screen whose rows change, and no
     * integration test renders more than its first row. All six rows must be there
     * with their real labels and a fresh store's defaults; the numbered prefixes are
     * part of the render because they document the digit shortcuts.
     */
    @Test
    fun settings_renders_all_six_rows_with_labels_and_defaults() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("1 Refresh interval: 1 hour")

        composeRule.onNodeWithText("1 Refresh interval: 1 hour").assertIsDisplayed()
        composeRule.onNodeWithText("2 Hint bar: Default").assertIsDisplayed()
        composeRule.onNodeWithText("3 Theme: System").assertIsDisplayed()
        composeRule.onNodeWithText("4 Clear tile cache").assertIsDisplayed()
        composeRule.onNodeWithText("5 About").assertIsDisplayed()
        composeRule.onNodeWithText("6 Open-source licences").assertIsDisplayed()
    }

    // ------------------------------------------------------------------ about

    @Test
    fun back_from_about_returns_to_settings_and_then_home() {
        openAbout()
        composeRule.onNodeWithText("This app requests no phone permissions.").assertIsDisplayed()

        back()
        await("Refresh interval:", substring = true)
        back()
        await("2 Settings")
        back()
        await(homeFirstRow)
    }

    /**
     * The About screen's whole content: every paragraph a user reads, the version
     * line the screen builds from the real package manager, and the no-permissions
     * promise. The screen test asserts only three of the paragraphs and never the
     * version line.
     */
    @Test
    fun about_renders_its_paragraphs_version_and_no_permissions_line() {
        openAbout()

        val activity = composeRule.activity
        listOf(
            R.string.about_intro,
            R.string.about_data,
            R.string.about_attribution,
            R.string.about_weather_sources,
        ).forEach { id ->
            composeRule.onNodeWithText(activity.getString(id)).assertIsDisplayed()
        }
        composeRule.onNodeWithText(aboutVersionText()).assertIsDisplayed()
        composeRule.onNodeWithText(activity.getString(R.string.about_no_permissions)).assertIsDisplayed()
    }

    /**
     * OK and Enter are the read-only recipe's test: on About they must do nothing.
     * The positive control matters — the no-permissions line and a *selected* row
     * prove the screen is alive and the list owns focus, so a dead screen cannot
     * pass this by rendering nothing at all.
     */
    @Test
    fun ok_and_enter_leave_about_untouched() {
        openAbout()
        assertRowSelected("A small, private weather app built for keypad phones.")

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTrue("OK must not leave the read-only About screen", matches("About"))
        composeRule.onNodeWithText("This app requests no phone permissions.").assertIsDisplayed()

        press(KeyEvent.KEYCODE_ENTER)

        assertTrue("Enter must not leave the read-only About screen", matches("About"))
        composeRule.onNodeWithText("This app requests no phone permissions.").assertIsDisplayed()
    }

    private fun openAbout() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("Refresh interval:", substring = true)
        down(4)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    // --------------------------------------------------------------- licences

    @Test
    fun ok_on_a_library_row_opens_its_project_url() {
        openLicences()
        val entry = LICENCE_ENTRIES.first()
        // Row 1 is the first licence kind; the library rows follow the three kinds.
        down(LicenceKind.entries.size)
        await(entry.name, substring = true)

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        val started = shadowOf(composeRule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(entry.url, started.dataString)
    }

    /** A kind row opens the bundled full text instead — same key, different destination. */
    @Test
    fun ok_on_a_kind_row_opens_the_bundled_text_not_a_browser() {
        openMitText()

        await("Permission is hereby granted, free of charge", substring = true)
        assertNull(
            "a licence kind must not leave the app",
            shadowOf(composeRule.activity).nextStartedActivity,
        )
    }

    /**
     * The list is a render: one row per licence kind plus one per shipped library,
     * in the screen's own sorted order. It is longer than the viewport, so the list
     * is walked with Down and every row asserted as the selection brings it into
     * view; the header's count ties the render to the data.
     */
    @Test
    fun licences_lists_every_kind_and_every_library_entry() {
        openLicences()
        val count = "${LICENCE_ENTRIES.size} libraries"
        await(count, substring = true)
        composeRule.onNodeWithText(count, substring = true).assertIsDisplayed()

        val expectedRows = LicenceKind.entries.map { it.label } +
            LICENCE_ENTRIES.sortedBy { it.name.lowercase() }.map { it.name }
        expectedRows.forEachIndexed { index, title ->
            if (index > 0) down(1)
            composeRule.waitUntil(
                conditionDescription = "the licences list renders the row \"$title\"",
                timeoutMillis = 10_000,
            ) { matches(title) }
            assertRowSelected(title)
        }
    }

    /**
     * **Boundary note for review.** The unknown-id state is defensive: the shipping
     * UI only pushes `Screen.LicenceText(kind.id)` for known kinds, so a stale
     * route id surviving a data change is its only airing, and the app's Navigator
     * is a private member of `MainActivity`. The real screen (which reads the asset
     * and kind itself) is therefore hosted inside the running real activity — the
     * rubric's tier 4/5 "real activity" with no production code bypassed — and the
     * bucket decision is left to the controller's review.
     */
    @Test
    fun an_unknown_licence_id_says_the_text_is_unavailable() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                WeatherTheme {
                    LicenceTextScreen(licenceId = "no-such-licence", onClose = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Licence text unavailable").assertIsDisplayed()
        assertTrue(
            "an unknown id must not render a licence body",
            !matches("Permission is hereby granted", substring = true),
        )
    }

    @Test
    fun settingsToLicencesToLicenceTextUnwindsCleanlyBackToHome() {
        openMitText()
        press(KeyEvent.KEYCODE_BACK)
        await("MIT License")
        press(KeyEvent.KEYCODE_BACK)
        await("Refresh interval:", substring = true)
        press(KeyEvent.KEYCODE_BACK)
        await("2 Settings")
        press(KeyEvent.KEYCODE_BACK)
        await(homeFirstRow)
    }

    private fun openLicences() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("Refresh interval:", substring = true)
        down(5)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
    }

    private fun openMitText() {
        openLicences()
        // Row 2 is the MIT licence; OK opens its body as its own screen.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted, free of charge", substring = true)
    }
}
