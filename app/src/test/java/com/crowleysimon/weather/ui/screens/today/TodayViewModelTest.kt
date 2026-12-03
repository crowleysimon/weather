package com.crowleysimon.weather.ui.screens.today

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TodayViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var settings: SettingsStore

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
        scope.cancel()
        database.close()
    }

    private fun viewModel() = TodayViewModel(locations, settings, forecasts)

    private suspend fun addLocation(name: String, zone: String): String = locations.add(
        GeoResult(name, "New South Wales", -34.42, 150.89, zone),
    )

    private suspend fun seedHour(locationId: String, startMs: Long) {
        database.forecastDao().putHourly(
            listOf(
                HourlyEntity(
                    locationId = locationId,
                    startEpochMs = startMs,
                    temperatureC = 9.7,
                    precipMm = 0.1,
                    precipProbabilityPct = 20,
                    weatherCode = 51,
                ),
            ),
        )
    }

    /** Naive local time for a zone, mapped the same way the repository maps API strings. */
    private fun localMs(localIso: String, zone: String): Long =
        java.time.LocalDateTime.parse(localIso)
            .atZone(java.time.ZoneId.of(zone))
            .toInstant()
            .toEpochMilli()

    @Test
    fun shows_only_remaining_hours_of_the_locations_local_day() = runTest {
        val id = addLocation("Wollongong", "Australia/Sydney")
        settings.setActiveLocationId(id)
        // 19:45 Sydney now; 18:00 is past, 20:00 remains, 00:00 tomorrow is the next day
        seedHour(id, localMs("2026-09-21T18:00", "Australia/Sydney"))
        seedHour(id, 1789984800000L) // 20:00 Sydney
        seedHour(id, localMs("2026-09-22T00:00", "Australia/Sydney"))

        val state = viewModel().state.first { it.hours.isNotEmpty() }

        assertEquals(listOf(1789984800000L), state.hours.map { it.startEpochMs })
        assertEquals("Wollongong", state.location?.name)
    }

    @Test
    fun end_of_day_follows_the_locations_zone_not_the_device() = runTest {
        val perth = addLocation("Perth", "Australia/Perth")
        settings.setActiveLocationId(perth)
        // Perth 18:30 on the 21st (= 10:30Z) is within Perth's day.
        seedHour(perth, 1789986600000L)
        // Perth 00:30 on the 22nd (= 16:30Z on the 21st) is next local day: a device-UTC
        // end-of-day (22nd 00:00Z) would wrongly include it.
        seedHour(perth, 1790008200000L)

        val state = viewModel().state.first { it.hours.isNotEmpty() }

        assertEquals(listOf(1789986600000L), state.hours.map { it.startEpochMs })
    }
}
