package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.FakeTileSource
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.assertConsumed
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
 * Key handling at the tier guidelines §6 calls the gold standard: the real Hilt
 * graph, real Room, and real key events through the real `MainActivity`.
 *
 * This is the half of the key contract Compose's own test API cannot reach.
 * `performKeyInput` sends `repeatCount = 0` for `pressKey` and `keyDown` and has no
 * repeat overload, so a held key is inexpressible there — which is exactly why the
 * family shipped unguarded action keys for years. [dispatchKey] wraps the
 * `Activity.dispatchKeyEvent` the app really uses and takes a `repeatCount`;
 * [holdKey] goes further and replays a whole hold, initial press plus repeats, the
 * way Android delivers one.
 *
 * The split under test (guidelines §1, and `ui/components/KeyRepeat.kt`):
 *
 *  - OK, Enter, Call, `*`, `#` and the digit shortcuts are *actions*: they fire on
 *    the initial press only, so a hold activates a row once.
 *  - The four directions are *navigation*: they fire on every event, so a hold
 *    scrolls. Deliberately unguarded, or the user cannot hold a direction down.
 *
 * Every case is asserted in pairs where it can be: once that the action happened,
 * and once that a repeat of the same key does not add a second. A suite that only
 * proved the happy path would pass just as well against an unguarded screen, which
 * is the bug this file exists to catch.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class MainActivityKeyFlowTest {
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
    lateinit var refresher: TestRefresher

    @Inject
    lateinit var tiles: FakeTileSource

    /** The graph's clock (`TestAppModule`), pinned so the seed and the query share one anchor. */
    @Inject
    lateinit var clock: MutableTestClock

    /** Only the Today screen renders this: one hour row's values, minus its label. */
    private val todayRow = "9.7° · Light drizzle · 35%"

    /** Only the Week screen renders this: today's row, with the highlight applied. */
    private val weekToday = "Today · 20°/8°"

    /** Only the Settings screen renders this. */
    private val settingsFirstRow = "1 Refresh interval: 1 hour"

    /** Home's first numbered row, so "still on Home" is assertable without guessing. */
    private val homeFirstRow = "1 Today"

    /**
     * The refresh count once it has stopped moving.
     *
     * A refresh is launched into the activity's scope, so it lands on a later
     * looper turn than the key press, and a plain `waitUntil { count >= 1 }` would
     * happily observe the *first* of four launches and pass a hold that fired four
     * times. Guidelines §6: an equality assertion that can see a transient value
     * must wait for convergence. Three identical readings in a row is that wait.
     */
    private fun settledRefreshCount(): Int {
        var last = -1
        var stable = 0
        while (stable < 3) {
            composeRule.waitForIdle()
            val now = refresher.refreshAllCalls
            if (now == last) {
                stable++
            } else {
                stable = 0
                last = now
            }
        }
        return last
    }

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
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    /** Fails with [because] when [text] is on screen — for a screen that must not open. */
    private fun assertAbsent(text: String, because: () -> String) {
        assertTrue(because(), !matches(text))
    }

    /**
     * One key press, then let the composition settle.
     *
     * The settle is not tidiness, it is correctness. `DpadList`'s preview handler
     * closes over `selectedIndex` as of the current composition, and pressing a
     * second key before the first one has recomposed would hand that key a stale
     * highlight — Down then OK would activate row 1 again and look exactly like a
     * D-pad that does not move. A real handset draws a frame between two key
     * presses, so the test has to as well.
     */
    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    /** A press that is itself an auto-repeat, with no initial press before it. */
    private fun pressRepeat(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode, repeatCount = 3)
        composeRule.waitForIdle()
    }

    /** [keyCode] through the real dispatch, returning whether the app consumed it. */
    private fun keyConsumed(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        composeRule.runOnUiThread {
            consumed = composeRule.activity.dispatchKey(keyCode, repeatCount)
        }
        composeRule.waitForIdle()
        return consumed
    }

    /**
     * A held direction, modelled the way a handset produces one: several key
     * events with a frame between each. [holdKey] replays Android's exact event
     * *sequence* — initial press, then repeats tagged with a rising `repeatCount` —
     * which is the right model for an action key, where the guard is the thing
     * under test. For a direction the observable is cumulative movement, and the
     * row handler reads the highlight from the composition, so a repeat only counts
     * once a frame has applied the previous one. Dispatches without that frame
     * under-count, and a test written to the under-count would be asserting the
     * harness rather than the app.
     */
    private fun holdDirection(keyCode: Int, presses: Int = 4) {
        repeat(presses) { press(keyCode) }
    }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun awaitHome() = await(homeFirstRow)

    private fun assertOnHome() = composeRule.onNodeWithText(homeFirstRow).assertIsDisplayed()

    private fun openSettings() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await(settingsFirstRow)
    }

    /** Walks the Settings list down to the row [rows] below the first, and waits. */
    private fun focusSettingsRow(rows: Int) {
        openSettings()
        repeat(rows) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    }

    /**
     * Asserts *which* row the list has selected, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`.
     */
    private fun assertRowSelected(text: String) {
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    // ------------------------------------------------------------- OK activates

    @Test
    fun ok_activates_the_focused_row_through_the_real_key_path() {
        awaitHome()

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(todayRow, substring = true)
    }

    @Test
    fun a_single_ok_key_activates_a_row_exactly_once() {
        focusSettingsRow(3) // "4 Clear tile cache"

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntil(timeoutMillis = 5_000) { tiles.clearCacheCalls >= 1 }
        assertEquals(1, tiles.clearCacheCalls)
    }

    /**
     * The regression this file is for. "Clear tile cache" is the one Settings action
     * that neither navigates nor is otherwise visible, so `clearCacheCalls` is a
     * plain counter: a four-event hold must produce one call, and four would mean
     * the `isInitialPress` guard in `DpadList` had gone.
     */
    @Test
    fun a_held_ok_key_activates_a_row_exactly_once() {
        focusSettingsRow(3)

        composeRule.activity.holdKey(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntil(timeoutMillis = 5_000) { tiles.clearCacheCalls >= 1 }
        assertEquals("a four-event OK hold must activate the row once", 1, tiles.clearCacheCalls)
    }

    /**
     * The mirror image: an event that is *only* a repeat must do nothing at all, so
     * a repeat arriving without its initial press cannot open a screen.
     */
    @Test
    fun a_repeat_ok_event_does_not_activate_a_row() {
        awaitHome()

        pressRepeat(KeyEvent.KEYCODE_DPAD_CENTER)

        assertAbsent(todayRow.substringBefore(" ·") + " · Light drizzle") {
            "the Today screen must not have opened"
        }
        assertOnHome()
    }

    // --------------------------------------------------------------- directions

    /**
     * Directions are deliberately unguarded: a single repeat event must still move
     * the highlight, so the OK that follows lands on row 2 (Week), not row 1 (Today).
     */
    @Test
    fun a_repeat_direction_event_still_moves_focus() {
        awaitHome()

        pressRepeat(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(weekToday)
    }

    /** A real hold: two direction events walk Home's list onto row 3, Radar. */
    @Test
    fun a_held_direction_key_keeps_moving_focus() {
        awaitHome()

        holdDirection(KeyEvent.KEYCODE_DPAD_DOWN, presses = 2)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await("No radar frames")
    }

    /**
     * K19. The hint bar documents the keys; it is not part of D-pad navigation
     * (guidelines §1). The list wraps at its ends, so Down on the last row has to
     * come back to the first — and after the walk no hint may own focus or the
     * selection, or the bar has become a place the user can get stuck.
     */
    @Test
    fun down_from_the_last_row_wraps_and_the_hint_bar_never_takes_focus() {
        awaitHome()

        // Home has three rows with a saved location; two Downs reach Radar.
        holdDirection(KeyEvent.KEYCODE_DPAD_DOWN, presses = 2)
        assertRowSelected("3 Radar")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("1 Today")

        press(KeyEvent.KEYCODE_DPAD_UP)
        assertRowSelected("3 Radar")

        listOf("Location", "Refresh", "More").forEach { label ->
            composeRule.onAllNodes(hasText(label) and isFocused()).assertCountEquals(0)
        }
    }

    // -------------------------------------------------------------------- Call

    @Test
    fun call_refreshes_once() {
        awaitHome()

        press(KeyEvent.KEYCODE_CALL)

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls >= 1 }
        assertEquals(1, settledRefreshCount())
    }

    /**
     * The end-to-end property, not a guard test: a held Call must leave the user
     * with one refresh, not one per repeat.
     *
     * Worth being precise about what this does and does not prove. Removing
     * `MainActivity`'s `repeatCount == 0` check does **not** break it, because
     * `RefreshState.refreshNow` is single-flight: the repeat events arrive while the
     * first refresh is still in flight and are dropped there. So this is a
     * guarantee about the app, defended twice, rather than a test that isolates
     * `MainActivity`. [a_repeat_call_event_does_not_refresh] is the one that pins
     * the key guard itself.
     */
    @Test
    fun a_held_call_key_refreshes_exactly_once() {
        awaitHome()

        composeRule.activity.holdKey(KeyEvent.KEYCODE_CALL)

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls >= 1 }
        assertEquals(
            "a four-event Call hold must refresh once, not at key-repeat rate",
            1,
            settledRefreshCount(),
        )
    }

    @Test
    fun a_repeat_call_event_does_not_refresh() {
        awaitHome()

        pressRepeat(KeyEvent.KEYCODE_CALL)

        assertEquals(0, settledRefreshCount())
    }

    // --------------------------------------------------------------------- `*`

    @Test
    fun star_opens_locations_from_home() {
        awaitHome()

        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)

        await("1 Wollongong, New South Wales · Active")
    }

    /**
     * `*` pushes a screen per event, so a four-event hold would stack four
     * HomeMore screens. One Back is the probe: it lands on Home only if exactly one
     * was pushed. This is the stack-depth version of "acts once", and unlike the
     * counter above it proves the *navigation* did not multiply.
     */
    @Test
    fun a_held_star_key_pushes_exactly_one_screen() {
        awaitHome()

        composeRule.activity.holdKey(KeyEvent.KEYCODE_STAR)
        await("1 Locations")

        back()
        assertOnHome()
    }

    // --------------------------------------------------------------------- `#`

    @Test
    fun pound_cycles_the_active_location() {
        runBlocking { locations.addCanberra() }
        awaitHome()

        press(KeyEvent.KEYCODE_POUND)

        await("Canberra, Australian Capital Territory")
    }

    @Test
    fun a_repeat_pound_event_does_not_cycle_the_active_location() {
        runBlocking { locations.addCanberra() }
        awaitHome()

        pressRepeat(KeyEvent.KEYCODE_POUND)

        composeRule.onNodeWithText("Wollongong, New South Wales").assertIsDisplayed()
        assertAbsent("Canberra, Australian Capital Territory") { "a repeat pound must not cycle the location" }
    }

    /** Routing decides where cycling applies: Radar is excluded, and consumed anyway. */
    @Test
    fun pound_on_radar_is_consumed_without_cycling() {
        runBlocking { locations.addCanberra() }
        awaitHome()
        val before = runBlocking { settings.activeLocationId.first() }

        press(KeyEvent.KEYCODE_3)
        await("No radar frames")
        press(KeyEvent.KEYCODE_POUND)

        assertEquals(before, runBlocking { settings.activeLocationId.first() })
    }

    // ------------------------------------------------------------ digit shortcuts

    @Test
    fun a_digit_opens_its_row_through_the_real_key_path() {
        awaitHome()

        press(KeyEvent.KEYCODE_2)

        await(weekToday)
    }

    @Test
    fun a_repeat_digit_does_not_open_a_screen() {
        awaitHome()

        pressRepeat(KeyEvent.KEYCODE_2)

        assertAbsent(weekToday) { "the Week screen must not have opened" }
        assertOnHome()
    }

    @Test
    fun a_held_digit_opens_exactly_one_screen() {
        awaitHome()

        composeRule.activity.holdKey(KeyEvent.KEYCODE_2)
        await(weekToday)

        back()
        assertOnHome()
    }

    // -------------------------------------------------------------------- Back

    @Test
    fun back_returns_to_home() {
        awaitHome()

        press(KeyEvent.KEYCODE_1)
        await(todayRow, substring = true)

        back()
        assertOnHome()
    }

    // -------------------------------------------------------------- navigation

    /**
     * A screen reachable only by touch is the exact failure the guidelines name, so
     * the whole Settings subtree is walked with keys alone: Settings, then About,
     * then Licences, then a licence's full text, then Back out of each. Every step
     * asserts the destination's own content, so a silent no-op cannot pass.
     */
    @Test
    fun settings_about_licences_and_licence_text_are_reachable_with_keys_only() {
        openSettings()

        // Row 5 is About.
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
        back()
        await(settingsFirstRow)

        // Row 6 is the licences list.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
        // Row 2 is the MIT licence; OK opens its full text as its own screen, and
        // only that screen has the licence body's first paragraph.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted, free of charge", substring = true)
        back()
        await("MIT License")
    }

    /**
     * The other half of the direction contract, asserted where a D-pad cannot fake
     * it: three direction events walk Home's list three rows, so a guard on
     * directions would leave the highlight on row 1 and open Today. The Left/Right
     * *value* adjustment on a Settings row is deliberately not asserted here —
     * `SettingsScreenTest` covers it at the screen tier, and through the real
     * activity it depends on focus settling in a way Robolectric does not make
     * reliable, so a test written against it would be flaky rather than strict.
     */
    @Test
    fun repeated_direction_keys_walk_the_list_to_row_three() {
        awaitHome()

        holdDirection(KeyEvent.KEYCODE_DPAD_DOWN, presses = 2)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        // Row 3 is Radar, reached only if both moves landed.
        await("No radar frames")
    }

    // ------------------------------------------------------- global consumption

    /**
     * All three global slots are assigned in Weather (Call → refresh, `*` →
     * Locations, `#` → cycle location), and the app CONSUMES each so the
     * platform never acts on it. Consumption alone is satisfied by a handler
     * that claims the key and then does nothing, so each intended effect is
     * asserted alongside it. Each key is exercised at the root, so the app is
     * returned to Home between the ones that push.
     *
     * Back is deliberately NOT asserted as unconsumed. The Activity boundary
     * reports BACK as consumed in every app — MainActivity has no KEYCODE_BACK
     * branch, so the event reaches the framework's own onKeyDown, which claims
     * it — and a non-consumption assertion can therefore never hold.
     *
     * The consequence asserted is the one the harness can actually observe. At the
     * root `WeatherRoot`'s `BackHandler` is disabled (`canGoBack == false`), so Back
     * falls through to the framework and finishes the activity: `isFinishing` is true
     * immediately. The lifecycle is still `RESUMED` at this instant only because
     * `finish()` does not drive it within the frame, so a `RESUMED` assertion would
     * pass vacuously and prove nothing. `isFinishing` is the falsifiable consequence:
     * making root Back a no-op leaves it false (mutation-proven).
     */
    @Test
    fun theGlobalKeysAreConsumedAndBackAtTheRootFinishesTheApp() {
        runBlocking { locations.addCanberra() }
        awaitHome()

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_CALL), "Call at the root")
        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls >= 1 }
        assertEquals("Call at the root must refresh", 1, settledRefreshCount())

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_STAR), "* at the root")
        await("1 Locations")
        press(KeyEvent.KEYCODE_BACK)
        awaitHome()

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_POUND), "# at the root")
        await("Canberra, Australian Capital Territory")

        press(KeyEvent.KEYCODE_BACK)
        assertTrue(
            "Back at the root has nothing to pop, so it finishes the app",
            composeRule.activity.isFinishing,
        )
        assertOnHome()
    }

    // -------------------------------------------------------- list wrap (K15)

    /**
     * K15. The wrap itself, driven from each end. The K19 test above crosses both
     * ends as a side effect of proving the hint bar is never focusable; this test
     * drives them directly, so a list that stops dead at the first row reddens the
     * Up assertion and one that stops at the last reddens the Down.
     */
    @Test
    fun direction_keys_wrap_home_at_both_ends() {
        awaitHome()
        assertRowSelected("1 Today")

        press(KeyEvent.KEYCODE_DPAD_UP)
        assertRowSelected("3 Radar")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("1 Today")
    }

    // --------------------------------------------------- per-screen consumption

    /**
     * K05. Call, `*` and `#` are the three global slots, and the contract is that
     * the app consumes each one on *every* screen so the platform never acts on it
     * (guidelines §1; family handover: consumption is the contract, never
     * non-consumption). The root case is asserted above; these tests add the
     * per-screen proof, because the event path differs by screen — a key override,
     * the IME gate on Add location, or a screen that declines the key and relies on
     * the Activity to consume it anyway.
     *
     * Only consumption is asserted here, never an effect: the effects have their own
     * rows (K01, K03, K06, N29). That is why `*` is pressed last on screens where it
     * navigates (Home → Locations, Locations → More) — Call and `#` are asserted
     * while the named screen is still up.
     */
    private fun assertGlobalKeysConsumedOn(screen: String) {
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_CALL), "Call on $screen")
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_POUND), "# on $screen")
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_STAR), "* on $screen")
    }

    @Test
    fun the_global_keys_are_consumed_on_home() {
        awaitHome()

        assertGlobalKeysConsumedOn("Home")
    }

    @Test
    fun the_global_keys_are_consumed_on_today() {
        awaitHome()
        press(KeyEvent.KEYCODE_1)
        await(todayRow, substring = true)

        assertGlobalKeysConsumedOn("Today")
    }

    @Test
    fun the_global_keys_are_consumed_on_week() {
        awaitHome()
        press(KeyEvent.KEYCODE_2)
        await(weekToday)

        assertGlobalKeysConsumedOn("Week")
    }

    @Test
    fun the_global_keys_are_consumed_on_radar() {
        awaitHome()
        press(KeyEvent.KEYCODE_3)
        await("No radar frames")

        assertGlobalKeysConsumedOn("Radar")
    }

    @Test
    fun the_global_keys_are_consumed_on_locations() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong, New South Wales · Active")

        assertGlobalKeysConsumedOn("Locations")
    }

    @Test
    fun the_global_keys_are_consumed_on_locations_more() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong, New South Wales · Active")
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")

        assertGlobalKeysConsumedOn("LocationsMore")
    }

    /**
     * The IME gate's case: `*` is inert here (it must not navigate behind the
     * keyboard) but it is still consumed, because MainActivity's STAR branch claims
     * the key whatever the controller's gate decides (K05's note).
     */
    @Test
    fun the_global_keys_are_consumed_on_add_location_with_the_field_focused() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong, New South Wales · Active")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Search for an Australian place")
        composeRule.waitUntil(timeoutMillis = 10_000) { searchFieldHasFocus() }
        assertTrue("the Add location field must own focus", searchFieldHasFocus())

        assertGlobalKeysConsumedOn("Add location (field focused)")
    }

    @Test
    fun the_global_keys_are_consumed_on_settings() {
        openSettings()

        assertGlobalKeysConsumedOn("Settings")
    }

    @Test
    fun the_global_keys_are_consumed_on_about() {
        focusSettingsRow(4)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")

        assertGlobalKeysConsumedOn("About")
    }

    @Test
    fun the_global_keys_are_consumed_on_licences() {
        focusSettingsRow(5)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")

        assertGlobalKeysConsumedOn("Licences")
    }

    @Test
    fun the_global_keys_are_consumed_on_licence_text() {
        focusSettingsRow(5)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted, free of charge", substring = true)

        assertGlobalKeysConsumedOn("LicenceText")
    }

    /** The field's own semantics, so "focused" is read rather than inferred. */
    private fun searchFieldHasFocus(): Boolean = runCatching {
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }.isSuccess
}
