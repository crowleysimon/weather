package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.network.CurrentBlock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.network.HourlyBlock
import com.crowleysimon.weather.network.OpenMeteoForecast
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForecastSnapshotTransactionTest {
    private val clock = Clock.fixed(Instant.parse("2026-09-21T11:30:00Z"), ZoneOffset.UTC)
    private val location = LocationEntity(
        "london", "London", null, 51.5, -0.1, "UTC", 0, 1L, 1L, deletedAt = null,
    )

    @Test
    fun mid_snapshot_failure_rolls_back_current_hourly_and_daily() = runTest {
        val database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), WeatherDatabase::class.java,
        ).allowMainThreadQueries().setQueryExecutor { it.run() }.build()
        try {
            database.locationDao().insert(location)
            val repository = ForecastRepository(database.forecastDao(), clock)
            val day = LocalDate.now(clock.withZone(ZoneOffset.UTC))
            repository.save(location, payload(day.toString(), 10.0))
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_new_daily BEFORE INSERT ON daily WHEN NEW.tempMinC < 0 " +
                    "BEGIN SELECT RAISE(ABORT, 'injected_daily_failure'); END",
            )
            assertThrows(Exception::class.java) {
                runBlocking { repository.save(location, payload(day.plusDays(2).toString(), -20.0)) }
            }
            assertEquals(10.0,
                repository.observeCurrent(location.id).first()!!.temperatureC, 0.01)
            assertEquals(10.0,
                database.forecastDao().observeHourly(location.id, 0L).first().last().temperatureC, 0.01)
            assertEquals(
                listOf(clock.millis() / 86_400_000L * 86_400_000L),
                repository.observeDaily(location.id).first().map { it.dateEpochMs },
            )
        } finally {
            database.close()
        }
    }

    private fun payload(day: String, temperature: Double) = OpenMeteoForecast(
        51.5, -0.1, 0, "UTC",
        CurrentBlock("${day}T10:00", temperature, temperature - 1, 50, 0.0, 3, 10.0, 180, 1),
        HourlyBlock(
            listOf("${day}T09:00", "${day}T10:00"), listOf(temperature - 1, temperature),
            listOf(20, 30), listOf(0.0, 0.0), List(2) { 3 }, List(2) { 1 },
        ),
        DailyBlock(
            listOf(day), listOf(3), listOf(temperature + 1), listOf(temperature - 1),
            listOf(0.1), listOf(40),
        ),
    )
}
