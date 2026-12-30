package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowCompat
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.FakeScheduler
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.holdKey
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings, driven the way a user drives it: one digit from Home, then the D-pad on
 * the row, with the consequences read out of the real DataStore, the real
 * `RefreshScheduler` binding and the real window.
 *
 * `SettingsScreenTest` covers the composable with a constructed ViewModel and
 * `SettingsViewModelTest` covers the arithmetic, so neither can see the two things
 * that only exist once the activity is alive:
 *
 *  - the interval row is not a label, it is the *schedule*. `MainActivity` collects
 *    `refreshIntervalHours` for the life of the activity and calls `RefreshScheduler`
 *    on every change. Nothing asserted that before, so the setting could have been
 *    cosmetic — the background refresh unreachable from the UI — with every screen
 *    test green, which is the shape of both bugs the guidelines record.
 *  - the theme row is not a label either: it decides the surface the status bar
 *    icons sit on, so the assertion here is the window's own
 *    `isAppearanceLightStatusBars`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SettingsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var scheduler: FakeScheduler

    private val homeFirstRow = "1 Today"
    private val intervalRow = "1 Refresh interval: 1 hour"
    private val hintBarRow = "2 Hint bar: Default"
    private val themeRow = "3 Theme: System"
    private val clearCacheRow = "4 Clear tile cache"
    /** The hint bar renders the key and the label as two nodes, so the label is the probe. */
    private val changeHint = "Change"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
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

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    /**
     * Home's fifth numbered row, which is Settings once a location is saved.
     *
     * Matched on a substring of the label so it also works when the interval row
     * already reads a persisted value other than the default.
     */
    private fun openSettings() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("Refresh interval:", substring = true)
    }

    private fun down(rows: Int) = repeat(rows) { press(KeyEvent.KEYCODE_DPAD_DOWN) }

    /** The hint bar documents only non-obvious shortcuts: ◀▶ Change on adjustable rows, hidden otherwise. */
    private fun assertHints(change: Boolean) {
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        if (change) {
            composeRule.onNodeWithText("◀▶").assertIsDisplayed()
            composeRule.onNodeWithText("Change").assertIsDisplayed()
        } else {
            composeRule.assertHintBarHidden()
            composeRule.onNodeWithText("Change").assertDoesNotExist()
        }
    }

    private fun lightStatusIcons(): Boolean {
        val activity = composeRule.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightStatusBars
    }

    // ------------------------------------------------------- the refresh schedule

    /**
     * The load-bearing test in this file: moving the interval row changes how often
     * the app refreshes, through the graph's own `RefreshScheduler` binding and the
     * live activity's collection of the setting.
     *
     * The row label alone would not do. The label is rendered from the same flow the
     * write completes, so a screen that showed it correctly while the scheduling
     * subscription was never wired up would pass a text-only assertion; the recorded
     * schedule is the part that can only be right if the real wiring ran.
     */
    @Test
    fun changing_the_interval_row_reschedules_the_background_refresh() {
        openSettings()

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("1 Refresh interval: 3 hours")
        composeRule.onNodeWithText("1 Refresh interval: 3 hours").assertIsDisplayed()
        assertEquals(3, runBlocking { settings.refreshIntervalHours.first() })
        assertEquals(
            "the activity must re-schedule with the new interval, got ${scheduler.scheduledHours}",
            3,
            scheduler.scheduledHours.last(),
        )
    }

    /** The schedule the app starts with, from a cold DataStore, on launch. */
    @Test
    fun the_launch_schedules_the_default_interval() {
        composeRule.waitUntil(timeoutMillis = 5_000) { scheduler.scheduledHours.isNotEmpty() }

        assertEquals(1, runBlocking { settings.refreshIntervalHours.first() })
        assertEquals(1, scheduler.scheduledHours.last())
    }

    /** The value cycles in both directions and wraps at both ends: 1 3 6 12. */
    @Test
    fun the_interval_row_cycles_in_both_directions() {
        openSettings()

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("1 Refresh interval: 3 hours")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("1 Refresh interval: 6 hours")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        await("1 Refresh interval: 3 hours")
        // Every step waits for the row to show the new value: the row is rendered from
        // the store, so a second press before the first write came back would read the
        // old value and step from the wrong rung.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("1 Refresh interval: 6 hours")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("1 Refresh interval: 12 hours")
        // Past the end of the ladder, so it wraps to the start.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await(intervalRow)

        assertEquals(1, runBlocking { settings.refreshIntervalHours.first() })
    }

    /**
     * Left/Right are directions, so they repeat: a held Right keeps stepping the
     * value, and the second event of the hold is what carries 3 hours to 6.
     *
     * The guidelines are explicit that only OK, Call, `*` and `#` are guarded, so
     * this is the behaviour being pinned and a test that "fixed" it would be the
     * regression. A guard on directions would leave the row on 3 hours.
     */
    @Test
    fun a_held_right_keeps_stepping_the_interval_value() {
        openSettings()

        composeRule.activity.holdKey(
            keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
            repeats = 1,
        ) { repeat ->
            // A handset draws a frame between repeats, and the row only advances once
            // the previous write has come back through the store — so the hold waits
            // for the first step, exactly as two real presses would be spaced.
            if (repeat == 0) await("1 Refresh interval: 3 hours")
        }

        await("1 Refresh interval: 6 hours")
        assertEquals(6, runBlocking { settings.refreshIntervalHours.first() })
    }

    /** Left/Right on a row with no value to adjust must change nothing. */
    @Test
    fun left_and_right_on_an_action_row_change_nothing() {
        openSettings()
        down(3)
        await(clearCacheRow)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_LEFT)

        composeRule.onNodeWithText(clearCacheRow).assertIsDisplayed()
        assertEquals(1, runBlocking { settings.refreshIntervalHours.first() })
        assertEquals(HintBarStyle.DEFAULT, runBlocking { settings.hintBarStyle.first() })
    }

    /** Each focused row advertises only the key that actually does something there. */
    @Test
    fun the_hint_bar_follows_the_focused_row() {
        openSettings()

        // Rows 1-3 adjust a value with OK.
        assertHints(change = true)
        down(1)
        await(hintBarRow)
        assertHints(change = true)
        down(1)
        await(themeRow)
        assertHints(change = true)

        // Rows 4-6 open an action; there is no value to change.
        down(1)
        await(clearCacheRow)
        assertHints(change = false)
        down(1)
        await("5 About")
        assertHints(change = false)
        down(1)
        await("6 Open-source licences")
        assertHints(change = false)
    }

    /** OK on an adjustable row changes its value, from the real D-pad into the store. */
    @Test
    fun ok_on_the_interval_row_advances_the_interval() {
        openSettings()

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await("1 Refresh interval: 3 hours")
        assertEquals(3, runBlocking { settings.refreshIntervalHours.first() })
        assertEquals(3, scheduler.scheduledHours.last())
    }

    /** Right on an action row still has no value to change and must stay inert. */
    @Test
    fun right_on_the_clear_cache_row_changes_nothing() {
        openSettings()
        down(3)
        await(clearCacheRow)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeRule.onNodeWithText(clearCacheRow).assertIsDisplayed()
        assertEquals(1, runBlocking { settings.refreshIntervalHours.first() })
        assertEquals(HintBarStyle.DEFAULT, runBlocking { settings.hintBarStyle.first() })
        assertHints(change = false)
    }

    // --------------------------------------------------------------- the hint bar

    /**
     * The hint bar *is* the documented key map, so switching it off is a change to
     * every screen — and it is applied by the activity, which provides
     * `LocalHintBarStyle` at the root. A screen-level test has to supply that
     * composition local itself, so the wiring from the setting to the bar is only
     * observable here.
     */
    @Test
    fun turning_the_hint_bar_off_removes_it_from_the_screen() {
        openSettings()
        down(1)
        await(hintBarRow)
        composeRule.onNodeWithText(changeHint).assertIsDisplayed()

        // Default -> Compact -> Off, waiting for each step to come back through the
        // store before the next press reads it.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("2 Hint bar: Compact")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("2 Hint bar: Off")
        assertTrue(
            "the hint bar must be gone once the setting says Off",
            !matches(changeHint),
        )
    }

    /** ...and it comes back, so Off is a reversible choice and not a one-way door. */
    @Test
    fun the_hint_bar_comes_back_when_the_setting_returns_to_default() {
        openSettings()
        down(1)
        // Each step waits for the row to show it, because the next press reads the
        // value back out of the store: a second press that arrives before the first
        // write has landed would step from the same rung and never reach Off.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("2 Hint bar: Compact")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("2 Hint bar: Off")
        assertTrue("the hint bar must be gone", !matches(changeHint))

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        await("2 Hint bar: Compact")
        press(KeyEvent.KEYCODE_DPAD_LEFT)

        await(hintBarRow)
        composeRule.onNodeWithText(changeHint).assertIsDisplayed()
    }

    // ----------------------------------------------------------------- the theme

    /**
     * The theme row drives the whole activity, and the platform-visible consequence
     * is which way the status bar icons point: on a light surface they must be dark
     * or they are invisible. This runs on a *dark* device (`+night`), so choosing
     * Light in the app has to flip the icons — a theme that recoloured the app but
     * not the window is the exact bug `StatusBarAppearanceTest` guards, and this
     * proves the user's route to that state works with real keys.
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp-night")
    fun choosing_a_light_theme_on_a_dark_device_flips_the_status_bar_icons() {
        openSettings()
        down(2)
        await(themeRow)
        assertTrue(
            "with the app on System and the device dark, the icons start light",
            !lightStatusIcons(),
        )

        // System -> Light is the first step of the cycle.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("3 Theme: Light")
        composeRule.waitUntil(timeoutMillis = 5_000) { lightStatusIcons() }
        assertTrue("a light app surface must get dark status bar icons", lightStatusIcons())
    }

    /** The theme change is a real write, not a label that recomposed. */
    @Test
    fun the_theme_row_writes_the_choice_through_to_the_store() {
        openSettings()
        down(2)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("3 Theme: Light")
        assertEquals(ThemeChoice.LIGHT, runBlocking { settings.themeChoice.first() })

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("3 Theme: Dark")
        assertEquals(ThemeChoice.DARK, runBlocking { settings.themeChoice.first() })
    }

    // ------------------------------------------------------------- persistence

    /**
     * The setting is a preference, so it has to outlive the screen that wrote it:
     * after the activity is recreated — a rotation, a low-memory kill, a cold start —
     * the row must read back the chosen interval *and* the new activity must
     * schedule from it.
     *
     * Both halves matter. A row that renders the stored value but is not re-observed
     * by a fresh activity would leave the app showing one interval and refreshing on
     * another, which no single-instance test can see.
     */
    @Test
    fun the_chosen_interval_survives_the_activity_being_recreated() {
        openSettings()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("1 Refresh interval: 3 hours")
        val scheduledBefore = scheduler.scheduledHours.size

        composeRule.activityRule.scenario.recreate()

        // The navigator stack is saved in instance state, so recreation keeps the user on Settings.
        await("1 Refresh interval: 3 hours")
        assertEquals(3, runBlocking { settings.refreshIntervalHours.first() })
        composeRule.waitUntil(timeoutMillis = 5_000) {
            scheduler.scheduledHours.size > scheduledBefore
        }
        assertEquals(
            "the recreated activity must re-schedule from the persisted interval",
            3,
            scheduler.scheduledHours.last(),
        )
        back()
        await("2 Settings")
        back()
        await(homeFirstRow)
    }

    // --------------------------------------------------------------- navigation

    /** Settings opens from HomeMore and Back returns through HomeMore to Home. */
    @Test
    fun back_from_settings_returns_home() {
        openSettings()

        back()
        await("2 Settings")
        back()

        await(homeFirstRow)
        composeRule.onNodeWithText(homeFirstRow).assertIsDisplayed()
    }
}
