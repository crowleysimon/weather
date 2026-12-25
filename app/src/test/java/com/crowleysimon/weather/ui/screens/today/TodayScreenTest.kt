package com.crowleysimon.weather.ui.screens.today

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.screens.TodayScreenRobot
import com.crowleysimon.weather.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TodayScreenTest {
    @get:Rule
    val composeRule = ScreenTestHarness()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val today = TodayScreenRobot(composeRule)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var settings: SettingsStore
    private lateinit var viewModel: TodayViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        forecasts = ForecastRepository(database.forecastDao(), clock)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        scope.cancel()
        database.close()
    }

    private fun setContent() {
        viewModel = TodayViewModel(locations, settings, forecasts)
        today.show(viewModel)
    }

    private suspend fun seed(hours: List<Long>) {
        val id = locations.add(
            GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
        )
        settings.setActiveLocationId(id)
        database.forecastDao().putHourly(
            hours.map { start ->
                HourlyEntity(
                    locationId = id,
                    startEpochMs = start,
                    temperatureC = 9.7,
                    precipMm = 0.1,
                    precipProbabilityPct = 20,
                    weatherCode = 51,
                )
            },
        )
    }

    @Test
    fun renders_remaining_hours_with_condition_and_chance() {
        runBlocking {
            // 8 pm Sydney: 9.7° with the fix's live condition code (51 → Light drizzle)
            seed(listOf(1789984800000L))
        }
        setContent()

        today.awaitText("Wollongong")
        today.awaitText("8 pm · 9.7° · Light drizzle · 20%")
        today.assertWeatherIconCount(1)
        today.assertHintBarHidden()
    }

    @Test
    fun empty_state_when_no_remaining_hours() {
        runBlocking { seed(emptyList()) }
        setContent()

        today.awaitText("No hours to show")
        today.assertWeatherIconCount(0)
        today.assertHintBarHidden()
    }

    @Test
    fun clamps_selection_when_hours_shrink() {
        val hour8pm = 1789984800000L // 2026-09-21 20:00 Australia/Sydney
        val hour9pm = 1789988400000L
        val locationId = runBlocking {
            val id = locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
            settings.setActiveLocationId(id)
            database.forecastDao().putHourly(
                listOf(hour8pm, hour9pm).map { start ->
                    HourlyEntity(
                        locationId = id,
                        startEpochMs = start,
                        temperatureC = 9.7,
                        precipMm = 0.1,
                        precipProbabilityPct = 20,
                        weatherCode = 51,
                    )
                },
            )
            id
        }
        setContent()

        today.awaitText("8 pm")
        today.awaitText("9 pm")

        // Move selection to the second (last) row.
        today.moveSelectionDown()
        today.assertSelectedHour("9 pm")

        // Shrink the list to one hour while the screen is still showing.
        runBlocking {
            database.forecastDao().deleteHourlyFor(locationId)
            database.forecastDao().putHourly(
                listOf(
                    HourlyEntity(
                        locationId = locationId,
                        startEpochMs = hour8pm,
                        temperatureC = 9.7,
                        precipMm = 0.1,
                        precipProbabilityPct = 20,
                        weatherCode = 51,
                    ),
                ),
            )
        }
        // The 9 pm row is gone; the remembered selection (index 1) is now past the
        // end. Without a clamp no row is selected and OK does nothing.
        today.awaitHourToDisappear("9 pm")
        today.assertSelectedHour("8 pm")
    }
}
