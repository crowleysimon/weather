package com.crowleysimon.weather

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.host.MainActivityHostRobot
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

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val host = MainActivityHostRobot(activityRobot)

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
            host.waitForIdle()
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
        host.awaitText("9.7°")
        host.assertTextDisplayed("Wollongong, New South Wales")
        host.assertTextDisplayed("9.7°")
        host.assertTextDisplayed("Overcast")
        host.assertTextDisplayed("1 Today")
    }

    @Test
    fun call_key_triggers_a_refresh() {
        host.pressCallKey()

        host.waitUntil(timeoutMillis = 5_000) {
            refresher.refreshAllCalls >= 1
        }
        assertEquals("a single Call must refresh exactly once", 1, settledRefreshCount())
    }

    @Test
    fun pound_cycles_the_active_location_through_the_real_graph() {
        host.awaitText("Wollongong, New South Wales")
        runBlocking { locations.addCanberra() }

        host.pressPoundKey()

        host.awaitText("Canberra, Australian Capital Territory", timeoutMillis = 5_000)
        host.assertTextDisplayed("Canberra, Australian Capital Territory")
    }

    @Test
    fun digit_one_opens_today_and_back_returns_home() {
        host.awaitText("Wollongong, New South Wales")

        host.pressTodayKey()
        host.awaitText("Today", timeoutMillis = 5_000)

        host.back()
        host.awaitText("9.7°", timeoutMillis = 5_000)
    }

    @Test
    fun digit_three_opens_radar() {
        host.awaitText("Wollongong, New South Wales")

        host.pressRadarKey()
        host.awaitText("Radar", timeoutMillis = 5_000)
    }
}
