package com.crowleysimon.weather.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.CurrentBlock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.HourlyBlock
import com.crowleysimon.weather.network.OpenMeteoForecast
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForecastRefresherTest {
    private data class Call(val latitude: Double, val longitude: Double, val timezone: String)

    private class FakeSource : ForecastSource {
        val calls = mutableListOf<Call>()
        var failForLatitude: Double? = null
        var failWith: Throwable? = null

        override suspend fun forecast(latitude: Double, longitude: Double, timezone: String): OpenMeteoForecast {
            calls += Call(latitude, longitude, timezone)
            failWith?.let { throw it }
            if (latitude == failForLatitude) throw IOException("simulated network failure")
            return payload(timezone)
        }

        private fun payload(zone: String) = OpenMeteoForecast(
            latitude = 0.0,
            longitude = 0.0,
            utcOffsetSeconds = 36000,
            timezone = zone,
            current = CurrentBlock(
                time = "2026-09-21T19:45",
                temperature2m = 9.7,
                apparentTemperature = 6.0,
                relativeHumidity2m = 81,
                precipitation = 0.0,
                weatherCode = 3,
                windSpeed10m = 19.3,
                windDirection10m = 85,
                isDay = 0,
            ),
            hourly = HourlyBlock(
                time = listOf("2026-09-21T20:00"),
                temperature2m = listOf(9.7),
                precipitationProbability = listOf(20),
                precipitation = listOf(0.1),
                weatherCode = listOf(51),
                isDay = listOf(0),
            ),
            daily = DailyBlock(
                time = listOf("2026-09-21"),
                weatherCode = listOf(3),
                temperature2mMax = listOf(19.8),
                temperature2mMin = listOf(8.2),
                precipitationSum = listOf(0.2),
                precipitationProbabilityMax = listOf(29),
            ),
        )
    }

    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var source: FakeSource
    private lateinit var refresher: OpenMeteoRefresher

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        forecasts = ForecastRepository(database.forecastDao(), clock)
        source = FakeSource()
        refresher = OpenMeteoRefresher(locations, forecasts, source, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun addLocation(name: String, latitude: Double): String = locations.add(
        GeoResult(
            name = name,
            admin1 = "New South Wales",
            latitude = latitude,
            longitude = 150.0,
            timezone = "Australia/Sydney",
        ),
    )

    @Test
    fun refresh_all_updates_every_active_location() = runTest {
        val first = addLocation("Wollongong", -34.0)
        val second = addLocation("Canberra", -35.0)

        assertTrue(refresher.refreshAll().succeeded)

        assertEquals(listOf(-34.0, -35.0), source.calls.map { it.latitude })
        assertEquals(listOf("Australia/Sydney", "Australia/Sydney"), source.calls.map { it.timezone })
        assertEquals(9.7, forecasts.observeCurrent(first).first()!!.temperatureC, 0.001)
        assertEquals(9.7, forecasts.observeCurrent(second).first()!!.temperatureC, 0.001)
    }

    @Test
    fun deleted_locations_are_skipped() = runTest {
        addLocation("Wollongong", -34.0)
        val deleted = addLocation("Canberra", -35.0)
        locations.delete(deleted)

        assertTrue(refresher.refreshAll().succeeded)

        assertEquals(listOf(-34.0), source.calls.map { it.latitude })
        assertNull(forecasts.observeCurrent(deleted).first())
    }

    @Test
    fun one_failure_does_not_stop_the_rest() = runTest {
        val ok = addLocation("Wollongong", -34.0)
        val failing = addLocation("Canberra", -35.0)
        source.failForLatitude = -35.0

        assertFalse(refresher.refreshAll().succeeded)

        assertEquals(2, source.calls.size)
        assertEquals(9.7, forecasts.observeCurrent(ok).first()!!.temperatureC, 0.001)
        assertNull(forecasts.observeCurrent(failing).first())
    }

    @Test
    fun empty_location_list_succeeds_without_calls() = runTest {
        assertTrue(refresher.refreshAll().succeeded)
        assertTrue(source.calls.isEmpty())
    }

    @Test
    fun refresh_one_targets_only_that_location() = runTest {
        val first = addLocation("Wollongong", -34.0)
        addLocation("Canberra", -35.0)

        assertTrue(refresher.refreshOne(first).succeeded)

        assertEquals(listOf(-34.0), source.calls.map { it.latitude })
        assertEquals(9.7, forecasts.observeCurrent(first).first()!!.temperatureC, 0.001)
    }

    @Test
    fun unexpected_failure_is_contained_and_returns_false() = runTest {
        val ok = addLocation("Wollongong", -34.0)
        source.failWith = IllegalStateException("malformed payload")

        assertFalse(refresher.refreshAll().succeeded)

        assertEquals(1, source.calls.size)
        assertNull(forecasts.observeCurrent(ok).first())
    }

    @Test
    fun refresh_one_with_missing_id_fails_without_calls() = runTest {
        assertTrue(!refresher.refreshOne("does-not-exist").succeeded)
        assertTrue(source.calls.isEmpty())
    }
}
