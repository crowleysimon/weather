package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForecastDaoTest {
    private lateinit var database: WeatherDatabase
    private lateinit var dao: ForecastDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        dao = database.forecastDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun current(locationId: String, observedAt: Long = 5_000L): CurrentEntity =
        CurrentEntity(
            locationId = locationId,
            temperatureC = 9.7,
            apparentC = 6.0,
            humidityPct = 81,
            windKph = 19.3,
            windDirectionDeg = 85,
            precipMm = 0.0,
            weatherCode = 3,
            observedAt = observedAt,
            updatedAt = observedAt,
        )

    private fun hour(locationId: String, startMs: Long): HourlyEntity =
        HourlyEntity(
            locationId = locationId,
            startEpochMs = startMs,
            temperatureC = 10.0,
            precipMm = 0.1,
            precipProbabilityPct = 20,
            weatherCode = 51,
        )

    private fun day(locationId: String, dateMs: Long): DailyEntity =
        DailyEntity(
            locationId = locationId,
            dateEpochMs = dateMs,
            tempMinC = 8.0,
            tempMaxC = 20.0,
            precipMm = 0.9,
            precipProbabilityMaxPct = 30,
            weatherCode = 51,
        )

    @Test
    fun putCurrent_upserts_one_row_per_location() = runTest {
        dao.putCurrent(current("a", observedAt = 1L))
        dao.putCurrent(current("a", observedAt = 2L))
        dao.putCurrent(current("b", observedAt = 3L))
        assertEquals(2L, dao.observeCurrent("a").first()?.observedAt)
        assertEquals(3L, dao.observeCurrent("b").first()?.observedAt)
    }

    @Test
    fun observeHourly_filters_from_and_orders() = runTest {
        dao.putHourly(listOf(hour("a", 3_000L), hour("a", 1_000L), hour("a", 2_000L)))
        assertEquals(listOf(2_000L, 3_000L), dao.observeHourly("a", fromMs = 2_000L).first().map { it.startEpochMs })
    }

    @Test
    fun observeDaily_limits_to_seven_ordered() = runTest {
        dao.putDaily((1L..9L).map { day("a", it * 1_000L) })
        assertEquals((1L..7L).map { it * 1_000L }, dao.observeDaily("a").first().map { it.dateEpochMs })
    }

    @Test
    fun pruneHourly_removes_only_rows_before_cutoff() = runTest {
        dao.putHourly(listOf(hour("a", 1_000L), hour("a", 2_000L), hour("a", 3_000L)))
        dao.pruneHourly("a", beforeMs = 2_000L)
        assertEquals(listOf(2_000L, 3_000L), dao.observeHourly("a", fromMs = 0L).first().map { it.startEpochMs })
    }

    @Test
    fun pruneDaily_removes_only_rows_before_cutoff() = runTest {
        dao.putDaily(listOf(day("a", 1_000L), day("a", 2_000L), day("a", 3_000L)))
        dao.pruneDaily("a", beforeMs = 2_000L)
        assertEquals(listOf(2_000L, 3_000L), dao.observeDaily("a").first().map { it.dateEpochMs })
    }

    @Test
    fun deleteForecastFor_clears_all_rows_of_that_location_only() = runTest {
        dao.putCurrent(current("a"))
        dao.putHourly(listOf(hour("a", 1L)))
        dao.putDaily(listOf(day("a", 1L)))
        dao.putCurrent(current("b"))
        dao.deleteForecastFor("a")
        assertNull(dao.observeCurrent("a").first())
        assertEquals(0, dao.observeHourly("a", fromMs = 0L).first().size)
        assertEquals(0, dao.observeDaily("a").first().size)
        assertEquals(5_000L, dao.observeCurrent("b").first()?.observedAt)
    }
}
