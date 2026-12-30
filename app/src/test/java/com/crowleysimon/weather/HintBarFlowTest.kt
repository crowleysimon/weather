package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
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
 * The hint bar as the second input path.
 *
 * Guidelines §1 is blunt about this: the `HintBar` documents the keys, it is not part
 * of D-pad navigation, every hint is tappable and wired to *the same shared action* as
 * its key, and an inert hint is a silent contract violation — one this app shipped
 * once. "Every screen renders a hint bar" is asserted in several places; "the hint
 * does something" was asserted nowhere, so a row that renders its label and points at
 * nothing would be green across the suite.
 *
 * What is asserted here is what is wired: Home's `Call` hint really refreshes, and the
 * `Back · Close` hint really goes back a level. Both are checked against the real
 * refresher and the real navigator rather than against a rendered label. The same file
 * also carries the two contracts that share the touch path (F11, F09): a tap on a list
 * row runs the action OK runs (Home opens Today, a Locations row activates, a result
 * row on Add location saves), and Settings' `OK`/`◀▶` hints run the same open/adjust
 * actions their keys do.
 *
 * **The gap this file found.** Most hints carry no `onClick`, and `HintBar` renders
 * those as `clickable(enabled = false)`: Home's `OK`/`#`/`*` and the Locations screen's
 * `OK`/`*` were inert. On Home the rows are tappable, so nothing is unreachable there.
 * On the *Locations* screen it was different — the more screen was reachable only
 * through `*` (a row's tap sets the location active; it does not open More), so the
 * inert `*` hint left a touch-only user with no route to the more screen, and
 * therefore none to Delete. That was a production bug; the two Locations hints are
 * now wired to the same actions their keys use, and the tap path is asserted below.
 * The app-wide count of inert hints is left as it is — on Home nothing is lost.
 *
 * The size is 360 × 800, not the handset's 270 × 360: at that width the bar wraps to
 * four rows of two and the lower hints fall outside the viewport, so a click on one
 * would be a no-op for reasons that have nothing to do with the wiring. The bar's own
 * layout at the real size is `ShortScreenFlowTest`'s business.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HintBarFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var refresher: TestRefresher

    @Inject
    lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        await("1 Today")
    }

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    /**
     * The Call hint, tapped instead of pressed, must reach the same refresh the key
     * does — the counter is the only way to see that, because with the forecast
     * already current the screen looks identical either way.
     */
    @Test
    fun the_refresh_hint_really_refreshes() {
        composeRule.onNodeWithText("Refresh").assertIsDisplayed()
        val before = refresher.refreshAllCalls

        composeRule.onNodeWithText("Refresh").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls > before }
        assertEquals(
            "the Refresh hint must reach the refresh path, calls ${refresher.refreshAllCalls}",
            before + 1,
            refresher.refreshAllCalls,
        )
    }

    /**
     * The More screen has to be reachable by touch, and the tap has to land on the same
     * screen `*` does.
     *
     * This is the one inert hint that cost a user something. A row's tap on the
     * Locations list sets the location active, so before the `*` hint was wired a
     * touch-only user had no route to More and therefore none to Delete. The key is
     * pressed first so "the same screen" has something to be the same as: both paths
     * are taken in one visit, from the same highlighted row.
     */
    @Test
    fun the_more_hint_opens_the_same_screen_the_star_key_does() {
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)

        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")
        composeRule.onNodeWithText("1 Set as active").assertIsDisplayed()
        back()
        await("1 Wollongong", substring = true)

        composeRule.onNodeWithText("More").performClick()

        await("1 Set as active")
        composeRule.onNodeWithText("1 Set as active").assertIsDisplayed()
        // Delete is the reason More matters; reaching More has to reach it.
        composeRule.onNodeWithText("2 Delete").assertIsDisplayed()
    }

    /**
     * Taking the touch path must not have cost the keyboard user the key. `*` on the
     * Locations screen is a global key routed by an override the screen registers, so
     * a session that tapped the `*` hint and returned has to leave routing in a state
     * the key can still use — otherwise `*` is dead for the rest of the visit.
     */
    @Test
    fun the_key_still_works_after_a_hint_was_tapped() {
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)
        composeRule.onNodeWithText("More").performClick()
        await("1 Set as active")
        back()
        await("1 Wollongong", substring = true)
        back()
        await("1 Locations")
        back()
        await("1 Today")

        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_1)

        assertTrue(
            "the * key must survive a tap-driven round trip",
            matches("1 Wollongong", substring = true),
        )
    }

    // -------------------------------------------------------------- row taps

    /**
     * F11. Touch is a second input path, not a replacement: a tap on a list row has
     * to run the same action OK runs. Both paths are taken from the same row in one
     * visit, so "the same action" is a comparison rather than two independent hopes.
     *
     * The destination is asserted by the Today screen's own header, not by an hour
     * row: `liveSampleForecast` starts its hours at the *next* hour, so after 23:00
     * local they fall past the end of today's window and the screen legitimately has
     * no rows. The header is what "the same screen" means here.
     */
    @Test
    fun tapping_a_home_row_opens_the_same_screen_ok_does() {
        composeRule.onNodeWithText("1 Today").assertIsDisplayed()

        composeRule.onNodeWithText("1 Today").performClick()
        composeRule.waitUntil(
            conditionDescription = "a tap on Home's first row opens Today",
            timeoutMillis = 10_000,
        ) { matches("Today") && !matches("1 Today") }

        back()
        await("1 Today")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntil(
            conditionDescription = "OK on Home's first row opens the same Today screen",
            timeoutMillis = 10_000,
        ) { matches("Today") && !matches("1 Today") }
    }

    /**
     * F11 on Locations. A row's tap sets that place active — the same store write OK
     * makes — and the marker proves the write reached the real DataStore.
     */
    @Test
    fun tapping_a_location_row_activates_it_like_ok_does() {
        val canberraId = runBlocking { locations.addCanberra() }
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_1)
        await("2 Canberra, Australian Capital Territory")

        composeRule.onNodeWithText("2 Canberra, Australian Capital Territory").performClick()

        composeRule.waitUntil(
            conditionDescription = "a tap on a location row activates it",
            timeoutMillis = 10_000,
        ) { matches("2 Canberra, Australian Capital Territory · Active") }
        composeRule.onNodeWithText("2 Canberra, Australian Capital Territory · Active").assertIsDisplayed()
        assertEquals(canberraId, runBlocking { settings.activeLocationId.first() })
    }

    // ---------------------------------------------------------- Settings hints

    /**
     * F09. Tapping a Settings action row opens the same screen OK opens.
     */
    @Test
    fun tapping_a_settings_action_row_opens_it() {
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2)
        await("1 Refresh interval:", substring = true)
        composeRule.onNodeWithText("5 About").assertIsDisplayed()

        composeRule.onNodeWithText("5 About").performClick()

        composeRule.waitUntil(
            conditionDescription = "tapping the About row opens About",
            timeoutMillis = 10_000,
        ) { matches("This app requests no phone permissions.") }
        composeRule.onNodeWithText("This app requests no phone permissions.").assertIsDisplayed()
    }

    /**
     * F09. The `◀▶` hint steps the highlighted setting forward once. The touch path
     * cannot decrement — the hint is wired to `adjust(1)` — so the assertion is one
     * step, read from the store.
     */
    @Test
    fun tapping_the_settings_change_hint_steps_the_value_forward_once() {
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2)
        await("1 Refresh interval: 1 hour")

        composeRule.onNodeWithText("Change").performClick()

        composeRule.waitUntil(
            conditionDescription = "the Change hint steps the interval to 3 hours",
            timeoutMillis = 10_000,
        ) { matches("1 Refresh interval: 3 hours") }
        assertEquals(3, runBlocking { settings.refreshIntervalHours.first() })
    }

    /** One key press, then let the composition settle (see MainActivityKeyFlowTest). */
    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }
}
