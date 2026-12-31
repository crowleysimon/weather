package com.crowleysimon.weather.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.OpenMeteoForecast
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.liveSampleForecast
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenMeteoRefresherConcurrencyTest {
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var repository: ForecastRepository
    private lateinit var id: String

    @Before fun setUp() = runTest {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), WeatherDatabase::class.java,
        ).allowMainThreadQueries().setQueryExecutor { it.run() }.build()
        repository = ForecastRepository(database.forecastDao(), CLOCK)
        locations = LocationRepository(database.locationDao(), database.forecastDao(), CLOCK)
        id = locations.addSample()
    }
    @After fun tearDown() { database.close() }

    @Test fun a_slow_older_request_cannot_win_over_a_newer_request() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val source = object : ForecastSource {
            override suspend fun forecast(latitude: Double, longitude: Double, timezone: String): OpenMeteoForecast {
                if (calls.incrementAndGet() == 1) {
                    started.complete(Unit)
                    release.await()
                    return liveSampleForecast(temperatureC = 1.0, clock = CLOCK)
                }
                return liveSampleForecast(temperatureC = 20.0, clock = CLOCK)
            }
        }
        val refresher = refresher(source)
        val old = async { refresher.refreshAll() }
        started.await()
        val newer = async { refresher.refreshOne(id) }
        runCurrent()
        assertEquals(1, calls.get())
        release.complete(Unit)
        assertEquals(RefreshResult.SUCCESS, old.await())
        assertEquals(RefreshResult.SUCCESS, newer.await())
        assertEquals(20.0, database.forecastDao().observeCurrent(id).first()!!.temperatureC, 0.0)
    }

    @Test fun deletion_during_a_fetch_cannot_resurrect_forecast_data() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val source = object : ForecastSource {
            override suspend fun forecast(latitude: Double, longitude: Double, timezone: String): OpenMeteoForecast {
                started.complete(Unit)
                release.await()
                return liveSampleForecast(clock = CLOCK)
            }
        }
        val pending = async { refresher(source).refreshOne(id) }
        started.await()
        locations.delete(id)
        release.complete(Unit)
        assertEquals(RefreshResult.SUCCESS, pending.await())
        assertNull(database.forecastDao().observeCurrent(id).first())
        assertEquals(0, database.forecastDao().observeHourly(id, 0).first().size)
        assertNull(locations.get(id))
    }

    private fun refresher(source: ForecastSource) = OpenMeteoRefresher(
        locations, repository, source, UnconfinedTestDispatcher(),
    )

    companion object {
        val CLOCK: Clock = Clock.fixed(Instant.parse("2026-09-21T10:05:00Z"), ZoneOffset.UTC)
    }
}
