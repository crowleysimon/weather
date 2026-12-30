package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.saveSample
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

/**
 * The real handset's viewport: 270 × 360 dp, the Doov R77 Pro the family targets
 * (guidelines §1).
 *
 * Every other flow test runs at `w360dp-h800dp`, which is more than twice the height.
 * That is deliberate for reachability work — a short viewport clips the
 * bottom-anchored hint bar, and guidelines §6 record that a clipped hint makes
 * `performClick` on it a silent no-op — but it also means a suite can be entirely
 * green on screens that simply *fit*, with nothing ever checking the short-screen
 * behaviour the target device actually has.
 *
 * Two things are checked here, on the real graph and with real key events:
 *
 *  - the height contract (guidelines §1): every screen's root is a `fillMaxSize`
 *    Column with a `weight(1f)` middle, so the hint bar stays pinned to the bottom
 *    instead of floating mid-screen. About is the interesting case, because it is the
 *    one screen with content *below* the list as well as the bar.
 *  - the long-text recipe: a licence body is taller than 360 dp, so the Down key has
 *    to scroll it, and scrolling is the only affordance that screen has. `DpadList` is
 *    a `LazyColumn`, so a paragraph that has scrolled out of the viewport leaves the
 *    semantics tree — which is how a scroll is observed from outside the composition.
 *    About's five blocks are taller than the list viewport too, so Down has to bring
 *    the version paragraph — the last block, half past the fold on entry — fully into
 *    view.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w270dp-h360dp")
class ShortScreenFlowTest {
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

    /**
     * The readiness marker for Home: the active location's title, composed in the
     * screen header whatever the list is doing. The first numbered row is not usable
     * as a gate at the 270 × 360 target — the conditions block fills the list
     * viewport, so `1 Today` sits below the fold and only enters the semantics tree
     * after the list is scrolled.
     */
    private val homeReady = "Wollongong, New South Wales"

    /** Early paragraph of the Apache 2.0 licence, visible on entry. */
    private val apacheHeader = "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"

    /** A later paragraph of the Apache 2.0 licence, far below the 360 dp fold on entry. */
    private val apacheSourceDef = "\"Source\" form shall mean"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        await(homeReady)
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

    // ------------------------------------------------------- the height contract

    /**
     * The hint bar documents the keys, so it has to be on screen at the real size —
     * and *pinned to the bottom*, not floating in the middle because a screen's root
     * wrapped its content instead of filling the height.
     */
    @Test
    fun the_hint_bar_is_pinned_to_the_bottom_on_the_real_handset_size() {
        composeRule.assertHintBarPinned("Refresh")

        press(KeyEvent.KEYCODE_2)
        await("Week")
        composeRule.assertHintBarHidden()

        back()
        await(homeReady)
    }

    /**
     * The height contract at the real 270 × 360 target, where Home used to be the one
     * screen that failed it: a fixed-content `CurrentBlock` sat above
     * `DpadList(weight(1f))` and the `HintBar`, so at this height the list and the bar
     * were squeezed to zero. The hints landed in the semantics tree but off-screen —
     * `guidelines.md` §1, "an inert hint is a silent contract violation". The
     * conditions block now scrolls inside the list, so the bar keeps its height: the
     * Refresh hint is *fully* inside the viewport (the recorded defect had it clipped
     * past the bottom edge, which `isDisplayed` alone would accept as a sliver) and a
     * tap reaches the refresh action.
     */
    @Test
    fun home_hint_bar_is_pinned_and_tappable_at_the_target_size() {
        composeRule.assertHintBarPinned("Refresh")
        composeRule.onNodeWithText("Refresh").assertIsDisplayed()
        assertTrue(
            "the Refresh hint must be fully inside the viewport, not clipped",
            !composeRule.onNodeWithText("Refresh").isNotDisplayed(),
        )

        val before = refresher.refreshAllCalls
        composeRule.onNodeWithText("Refresh").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls > before }
        assertEquals(
            "a tap on Refresh must reach the refresh path at the target size",
            before + 1,
            refresher.refreshAllCalls,
        )
    }

    /**
     * About is the one screen with content *below* the list as well as the bar, so
     * it is where a root that fails the height contract shows: the bar floats up and
     * the closing line is pushed off the bottom.
     */
    @Test
    fun about_keeps_its_closing_line_and_hides_the_hint_bar() {
        openAbout()

        composeRule.onNodeWithText("This app requests no phone permissions.").assertIsDisplayed()
        composeRule.assertHintBarHidden()
    }

    /**
     * About's only affordance is scrolling. Hiding the empty HintBar frees enough
     * height for About's five paragraphs to fit at 360 dp, so this test constrains
     * the viewport to 240 dp to prove Down still brings the version paragraph into view.
     */
    @Test
    @Config(qualifiers = "w270dp-h240dp")
    fun down_scrolls_about_to_its_last_paragraph() {
        openAbout()

        assertTrue(
            "the version paragraph must start below the list's fold at 240 dp",
            versionIsBelowTheFold(),
        )

        down(4)

        assertTrue(
            "Down must scroll the version paragraph fully into view",
            !versionIsBelowTheFold(),
        )
        composeRule.onNodeWithText(versionText(), substring = true).assertIsDisplayed()
    }

    // --------------------------------------------------- the rest of the walk

    /**
     * The height contract for the screens the first walk does not visit, all at the
     * real 270 × 360 handset: the bar stays pinned to the bottom and every hint is
     * inside the viewport, so none of its taps is the silent no-op the family
     * guidelines warn about. Home carries the same contract in its own test above.
     * Each case ends on a hint its bar carries — `Close`, or Add location's `Results`
     * while its field owns focus — so the pin is measured on the same node the
     * visibility assertion checks.
     */
    @Test
    fun today_hides_its_hint_bar_at_the_target_size() {
        press(KeyEvent.KEYCODE_1)
        await("Today")

        composeRule.assertHintBarHidden()
    }

    @Test
    fun radar_keeps_its_hint_bar_pinned_and_visible_at_the_target_size() {
        press(KeyEvent.KEYCODE_3)
        await("No radar frames")

        assertPinnedAndVisible("Retry")
    }

    @Test
    fun settings_keeps_its_hint_bar_pinned_and_visible_at_the_target_size() {
        openSettings()

        assertPinnedAndVisible("Change")
    }

    @Test
    fun licences_hides_its_hint_bar_at_the_target_size() {
        openLicences()

        composeRule.assertHintBarHidden()
    }

    @Test
    fun licence_text_hides_its_hint_bar_at_the_target_size() {
        openMitText()

        composeRule.assertHintBarHidden()
    }

    @Test
    fun locations_keeps_its_hint_bar_pinned_and_visible_at_the_target_size() {
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)

        assertPinnedAndVisible("More")
    }

    @Test
    fun the_more_screen_hides_its_hint_bar_at_the_target_size() {
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")

        composeRule.assertHintBarHidden()
    }

    @Test
    fun add_location_keeps_its_hint_bar_pinned_and_visible_at_the_target_size() {
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)
        down(1)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Search for an Australian place")

        // The query is empty, so there is nothing to save: the bar offers Back and
        // the results route instead of promising Save.
        assertPinnedAndVisible("Back", "Results")
    }

    // ------------------------------------------------------------- long text

    /**
     * The scroll itself: walking Down through the Apache 2.0 licence pushes its
     * opening terms heading out of the lazy viewport, which is observable from
     * outside the composition because the list is lazy.
     */
    @Test
    fun down_scrolls_a_licence_paragraph_out_of_view() {
        openApacheText()
        await(apacheHeader, substring = true)

        down(7)

        composeRule.waitUntil(timeoutMillis = 5_000) { !matches(apacheHeader, substring = true) }
        assertTrue(
            "a licence paragraph must scroll out of the 360 dp viewport",
            !matches(apacheHeader, substring = true),
        )
    }

    /**
     * ...and the scroll goes *down*, not just "something disappeared": a later
     * paragraph of Apache 2.0, far below the fold on entry, is on screen after
     * walking down. Together the two directions rule out a test that would pass
     * on a list that merely emptied.
     */
    @Test
    fun scrolling_brings_the_end_of_the_licence_into_view() {
        openApacheText()
        assertTrue(
            "the later paragraph must start below the fold at 360 dp",
            !matches(apacheSourceDef, substring = true),
        )

        down(7)

        await(apacheSourceDef, substring = true)
    }

    /**
     * Scrolling a read-only screen must not navigate away from it: the user is
     * reading, and a screen that swapped under the D-pad would be unusable.
     */
    @Test
    fun scrolling_the_licence_body_keeps_the_screen_and_back_returns_to_the_list() {
        openApacheText()
        down(7)
        await(apacheSourceDef, substring = true)

        composeRule.onNodeWithText(apacheSourceDef, substring = true).assertIsDisplayed()
        back()
        await("MIT License")
    }

    // ------------------------------------------------------------------ helpers

    /** The version line About builds from the real package manager. */
    private fun versionText(): String {
        val activity = composeRule.activity
        val versionName = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return activity.getString(R.string.about_version, versionName)
    }

    /** True while the version block is uncomposed or its bottom edge sits past the list's viewport edge. */
    private fun versionIsBelowTheFold(): Boolean {
        if (!matches(versionText(), substring = true)) return true
        val viewport = composeRule.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val version = composeRule.onNodeWithText(versionText(), substring = true)
            .getUnclippedBoundsInRoot()
        return version.bottom > viewport.bottom
    }

    private fun openAbout() {
        openSettings()
        down(4)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    private fun openMitText() {
        openSettings()
        down(5)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
        // Row 2 is the MIT licence; OK opens its body as its own screen.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted", substring = true)
    }

    private fun openApacheText() {
        openLicences()
        // Row 1 is Apache 2.0; OK opens its body as its own screen.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await(apacheHeader, substring = true)
    }

    /** Settings row 6 opens the licences list; row 1 (Apache) is its first render. */
    private fun openLicences() {
        openSettings()
        down(5)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
    }

    /** The height contract at the target size: pinned bar and every hint on screen. */
    private fun assertPinnedAndVisible(vararg hints: String) {
        composeRule.assertHintBarPinned(hints.last())
        hints.forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
    }

    private fun openSettings() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("Refresh interval:", substring = true)
    }
}
