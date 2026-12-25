package com.crowleysimon.weather

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.host.ColdStartHostRobot
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A relaunch with saved rows must not pass through the empty state.
 *
 * The activity is launched by the test, after the real graph has been seeded, so this
 * is a cold start rather than the post-launch seeding most flow tests use. The clock
 * is held still until the first frame has been rendered, making the initial
 * `HomeUiState` observable instead of racing Room's emission.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HomeColdStartFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val coldStart = ColdStartHostRobot()

    @get:Rule(order = 1)
    val composeRule = coldStart.composeRule

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample("Manly")
            forecasts.saveSample(locations.get(id)!!)
        }
    }

    @After
    fun tearDown() {
        coldStart.restoreClockAutoAdvance()
    }

    @Test
    fun a_cold_start_with_a_saved_location_never_shows_the_empty_home() {
        coldStart.assertSavedLocationSkipsEmptyHomeDuringColdStart()
    }
}
