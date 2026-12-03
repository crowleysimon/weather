package com.crowleysimon.weather.ui.screens.week

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeekViewModelTest {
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

    private fun viewModel() = WeekViewModel(locations, settings, forecasts, clock)

    private fun localDayStart(date: String, zone: String): Long =
        java.time.LocalDate.parse(date)
            .atStartOfDay(java.time.ZoneId.of(zone))
            .toInstant()
            .toEpochMilli()

    private suspend fun seed(zone: String = "Australia/Sydney"): String {
        val id = locations.add(GeoResult("Wollongong", "New South Wales", -34.42, 150.89, zone))
        settings.setActiveLocationId(id)
        database.forecastDao().putDaily(
            (21..27).map { day ->
                DailyEntity(
                    locationId = id,
                    dateEpochMs = localDayStart("2026-09-$day", zone),
                    tempMinC = 8.2,
                    tempMaxC = 19.8,
                    precipMm = if (day == 23) 0.9 else 0.0,
                    precipProbabilityMaxPct = if (day == 23) 30 else 5,
                    weatherCode = if (day == 23) 51 else 3,
                )
            },
        )
        return id
    }

    @Test
    fun exposes_the_active_locations_week_with_todays_start() = runTest {
        seed()
        val state = viewModel().state.first { it.days.isNotEmpty() }

        assertEquals(7, state.days.size)
        assertEquals("Wollongong", state.location?.name)
        assertEquals(localDayStart("2026-09-21", "Australia/Sydney"), state.todayStartMs)
    }

    @Test
    fun todays_start_follows_the_location_zone() = runTest {
        seed(zone = "Australia/Perth")
        val state = viewModel().state.first { it.days.isNotEmpty() }

        assertEquals(localDayStart("2026-09-21", "Australia/Perth"), state.todayStartMs)
        // Perth's day start is two hours later in UTC than Sydney's
        assertEquals(
            localDayStart("2026-09-21", "Australia/Sydney") + 2 * 3_600_000L,
            state.todayStartMs,
        )
    }

    @Test
    fun no_location_means_empty_state() = runTest {
        val state = viewModel().state.first()
        assertEquals(null, state.location)
        assertEquals(emptyList<DailyEntity>(), state.days)
    }
}
