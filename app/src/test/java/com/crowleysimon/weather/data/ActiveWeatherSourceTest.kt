package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ActiveWeatherSourceTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var settings: SettingsStore
    private lateinit var source: ActiveWeatherSource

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
        source = ActiveWeatherSource(locations, settings, forecasts)
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private fun geo(name: String) = GeoResult(name, "New South Wales", -34.42, 150.89, "Australia/Sydney")

    private suspend fun putCurrent(locationId: String, code: Int) {
        database.forecastDao().putCurrent(
            CurrentEntity(
                locationId = locationId,
                temperatureC = 9.7,
                apparentC = 6.0,
                humidityPct = 81,
                windKph = 19.3,
                windDirectionDeg = 85,
                precipMm = 0.0,
                weatherCode = code,
                observedAt = 1L,
                updatedAt = 1L,
            ),
        )
    }

    @Test
    fun no_saved_location_means_fallback() = runTest {
        assertNull(source.family.first())
    }

    @Test
    fun location_without_a_current_row_means_fallback() = runTest {
        locations.add(geo("Wollongong"))
        assertNull(source.family.first())
    }

    @Test
    fun a_known_code_selects_its_family() = runTest {
        val id = locations.add(geo("Wollongong"))
        settings.setActiveLocationId(id)
        putCurrent(id, 61)
        assertEquals(WeatherFamily.RAIN, source.family.first())
    }

    @Test
    fun unknown_and_missing_codes_mean_fallback() = runTest {
        val id = locations.add(geo("Wollongong"))
        settings.setActiveLocationId(id)
        putCurrent(id, 42)
        assertNull(source.family.first())
        putCurrent(id, -1)
        assertNull(source.family.first())
    }

    @Test
    fun switching_the_active_location_follows() = runTest {
        val a = locations.add(geo("Wollongong"))
        val b = locations.add(geo("Canberra"))
        putCurrent(a, 0)
        putCurrent(b, 95)
        settings.setActiveLocationId(a)
        assertEquals(WeatherFamily.CLEAR, source.family.first())
        settings.setActiveLocationId(b)
        assertEquals(WeatherFamily.STORM, source.family.first())
    }

    @Test
    fun deleting_the_active_location_falls_back_to_the_first_saved() = runTest {
        val a = locations.add(geo("Wollongong"))
        val b = locations.add(geo("Canberra"))
        putCurrent(a, 45)
        putCurrent(b, 71)
        settings.setActiveLocationId(b)
        assertEquals(WeatherFamily.SNOW, source.family.first())
        locations.delete(b)
        assertEquals(WeatherFamily.FOG, source.family.first())
    }

    @Test
    fun a_new_current_row_changes_the_family() = runTest {
        val id = locations.add(geo("Wollongong"))
        settings.setActiveLocationId(id)
        putCurrent(id, 0)
        assertEquals(WeatherFamily.CLEAR, source.family.first())
        putCurrent(id, 95)
        assertEquals(WeatherFamily.STORM, source.family.first())
    }
}
