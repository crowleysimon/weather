package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsDisplayed
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The load-bearing real-graph test (§6.4): the whole Hilt graph, in-memory Room,
 * and the real MainActivity. Seeding here is post-launch (rules run first), so the
 * assertions wait for Room flows to land rather than racing them.
 *
 * The key-event depth lives next door in `MainActivityKeyFlowTest`; this file stays
 * the short canonical example of the shape.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class MainActivityFlowTest {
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

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking { seedForecast() }
    }

    private suspend fun seedForecast() {
        val id = locations.addSample()
        forecasts.saveSample(locations.get(id)!!)
    }

    /**
     * The refresh count once it has stopped moving.
     *
     * A refresh lands on a later looper turn than the key press, so
     * `waitUntil { count >= 1 }` followed by `assertEquals(1, count)` can observe the
     * *first* launch and pass a Call that refreshed again behind it. Guidelines §6: an
     * equality assertion that can see a transient value must wait for convergence.
     * Three identical readings in a row is that wait. Same shape as
     * `MainActivityKeyFlowTest.settledRefreshCount`.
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

    @Test
    fun home_renders_seeded_forecast_from_the_real_graph() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("9.7°").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Wollongong, New South Wales").assertIsDisplayed()
        composeRule.onAllNodesWithText("9.7°").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Overcast").assertIsDisplayed()
        composeRule.onNodeWithText("1 Today").assertIsDisplayed()
    }

    @Test
    fun call_key_triggers_a_refresh() {
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            refresher.refreshAllCalls >= 1
        }
        assertEquals("a single Call must refresh exactly once", 1, settledRefreshCount())
    }

    @Test
    fun pound_cycles_the_active_location_through_the_real_graph() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Wollongong, New South Wales").fetchSemanticsNodes().isNotEmpty()
        }
        runBlocking { locations.addCanberra() }

        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Canberra, Australian Capital Territory").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Canberra, Australian Capital Territory").assertIsDisplayed()
    }

    @Test
    fun digit_one_opens_today_and_back_returns_home() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Wollongong, New South Wales").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.One) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Today").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("9.7°").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun digit_three_opens_radar() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Wollongong, New South Wales").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.Three) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Radar").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
