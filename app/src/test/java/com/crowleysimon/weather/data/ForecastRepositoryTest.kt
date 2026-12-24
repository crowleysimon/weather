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
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForecastRepositoryTest {
    private lateinit var database: WeatherDatabase
    private lateinit var repository: ForecastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)

    // Hand-derived epochs (UTC+10 on 2026-09-21; see 2026-09-21 design spec probes)
    private val sydneyMidnightMs = 1789912800000L
    private val sydney2000Ms = 1789984800000L
    private val perthMidnightMs = 1789920000000L
    private val nowMs = 1789983900000L
    private val todayStartMinus24h = 1789826400000L
    private val todayStartMinus48h = 1789740000000L

    private val location = LocationEntity(
        id = "loc-1",
        name = "Wollongong",
        admin1 = "New South Wales",
        latitude = -34.42,
        longitude = 150.89,
        timezone = "Australia/Sydney",
        order = 0,
        createdAt = 1L,
        updatedAt = 1L,
        deletedAt = null,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = ForecastRepository(database.forecastDao(), clock)
        kotlinx.coroutines.runBlocking { database.locationDao().insert(location) }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun payload(zone: String = "Australia/Sydney") = OpenMeteoForecast(
        latitude = -34.42,
        longitude = 150.89,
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
            time = listOf("2026-09-21T00:00", "2026-09-21T20:00"),
            temperature2m = listOf(12.6, 9.7),
            precipitationProbability = listOf(0, null),
            precipitation = listOf(0.0, 0.1),
            weatherCode = listOf(3, null),
            isDay = listOf(0, 1),
        ),
        daily = DailyBlock(
            time = listOf("2026-09-21", "2026-09-22"),
            weatherCode = listOf(51, null),
            temperature2mMax = listOf(19.8, 12.8),
            temperature2mMin = listOf(8.2, 6.5),
            precipitationSum = listOf(0.2, 0.2),
            precipitationProbabilityMax = listOf(29, null),
        ),
    )

    @Test
    fun save_maps_current_hourly_and_daily() = runTest {
        repository.save(location, payload())

        val current = repository.observeCurrent(location.id).first()
        assertEquals(9.7, current?.temperatureC!!, 0.001)
        assertEquals(6.0, current.apparentC, 0.001)
        assertEquals(81, current.humidityPct)
        assertEquals(19.3, current.windKph, 0.001)
        assertEquals(85, current.windDirectionDeg)
        assertEquals(3, current.weatherCode)
        assertEquals(false, current.isDay)
        assertEquals(nowMs, current.updatedAt)

        val hourly = database.forecastDao().observeHourly(location.id, 0L).first()
        assertEquals(listOf(sydneyMidnightMs, sydney2000Ms), hourly.map { it.startEpochMs })
        assertEquals(listOf(0, null), hourly.map { it.precipProbabilityPct }) // unknown stays unknown
        assertEquals(listOf(3, -1), hourly.map { it.weatherCode }) // null code → -1 (Unknown)
        assertEquals(listOf(false, true), hourly.map { it.isDay })

        val daily = repository.observeDaily(location.id).first()
        assertEquals(listOf(sydneyMidnightMs, sydneyMidnightMs + 86_400_000L), daily.map { it.dateEpochMs })
        assertEquals(listOf(19.8, 12.8), daily.map { it.tempMaxC })
        assertEquals(listOf(8.2, 6.5), daily.map { it.tempMinC })
        assertEquals(listOf(29, null), daily.map { it.precipProbabilityMaxPct })
    }

    @Test
    fun save_rejects_short_parallel_arrays_without_touching_existing_snapshot() = runTest {
        repository.save(location, payload())
        val beforeCurrent = repository.observeCurrent(location.id).first()
        val beforeHourly = database.forecastDao().observeHourly(location.id, 0L).first()
        val malformed = payload().copy(
            hourly = payload().hourly!!.copy(temperature2m = listOf(9.7)),
        )
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { repository.save(location, malformed) }
        }
        assertEquals(beforeCurrent, repository.observeCurrent(location.id).first())
        assertEquals(beforeHourly, database.forecastDao().observeHourly(location.id, 0L).first())
    }

    @Test
    fun save_rejects_excess_and_missing_required_values() = runTest {
        val h = payload().hourly!!
        val oversized = payload().copy(hourly = h.copy(time = List(169) { "bad" }))
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { repository.save(location, oversized) }
        }
        assertNull(repository.observeCurrent(location.id).first())

        val nullDay = payload().copy(
            current = payload().current!!.copy(precipitation = null, isDay = null),
            hourly = h.copy(precipitation = listOf(null, null), isDay = listOf(0, null)),
            daily = payload().daily!!.copy(
                precipitationSum = listOf(null, null), precipitationProbabilityMax = listOf(null, null),
            ),
        )
        repository.save(location, nullDay)
        val unknownCurrent = repository.observeCurrent(location.id).first()!!
        assertNull(unknownCurrent.precipMm)
        assertNull(unknownCurrent.isDay)
        assertNull(database.forecastDao().observeHourly(location.id, 0L).first().last().precipMm)
        assertNull(database.forecastDao().observeHourly(location.id, 0L).first().last().isDay)
        assertNull(repository.observeDaily(location.id).first().last().precipMm)
        assertNull(repository.observeDaily(location.id).first().last().precipProbabilityMaxPct)
    }

    @Test
    fun save_replaces_stale_window_rows_and_allows_an_absent_daily_block() = runTest {
        repository.save(location, payload())
        val missingAndShorter = payload().copy(
            hourly = payload().hourly!!.let { block ->
                block.copy(
                    time = block.time.take(1),
                    temperature2m = block.temperature2m.take(1),
                    precipitationProbability = block.precipitationProbability.take(1),
                    precipitation = block.precipitation.take(1),
                    weatherCode = block.weatherCode.take(1),
                    isDay = block.isDay.take(1),
                )
            },
            daily = null,
        )

        repository.save(location, missingAndShorter)

        assertEquals(listOf(sydneyMidnightMs),
            database.forecastDao().observeHourly(location.id, 0L).first().map { it.startEpochMs })
        assertTrue(repository.observeDaily(location.id).first().isEmpty())
        assertEquals(9.7, repository.observeCurrent(location.id).first()!!.temperatureC, 0.001)
    }

    @Test
    fun save_prunes_hourly_older_than_yesterdays_start_and_past_days() = runTest {
        val dao = database.forecastDao()
        // Stale rows from before this refresh
        dao.putHourly(
            listOf(
                HourlyEntity(location.id, todayStartMinus48h, 5.0, 0.0, 0, 1),
            ),
        )
        dao.putDaily(
            listOf(
                DailyEntity(location.id, sydneyMidnightMs - 86_400_000L, 5.0, 15.0, 0.0, 0, 1),
            ),
        )

        repository.save(location, payload())

        val hourly = dao.observeHourly(location.id, 0L).first().map { it.startEpochMs }
        assertEquals(listOf(sydneyMidnightMs, sydney2000Ms), hourly) // stale row pruned
        val daily = repository.observeDaily(location.id).first().map { it.dateEpochMs }
        assertEquals(listOf(sydneyMidnightMs, sydneyMidnightMs + 86_400_000L), daily) // yesterday pruned
    }

    @Test
    fun save_keeps_yesterdays_tail_within_grace() = runTest {
        val dao = database.forecastDao()
        dao.putHourly(
            listOf(
                HourlyEntity(location.id, todayStartMinus24h, 5.0, 0.0, 0, 1),
            ),
        )
        repository.save(location, payload())
        val hourly = dao.observeHourly(location.id, 0L).first().map { it.startEpochMs }
        assertEquals(listOf(todayStartMinus24h, sydneyMidnightMs, sydney2000Ms), hourly)
    }

    @Test
    fun observeHourlyFromNow_filters_past_hours() = runTest {
        val dao = database.forecastDao()
        dao.putHourly(
            listOf(
                HourlyEntity(location.id, todayStartMinus24h, 5.0, 0.0, 0, 1),
                HourlyEntity(location.id, sydney2000Ms, 9.7, 0.1, 20, 51),
            ),
        )
        val rows = repository.observeHourlyFromNow(location.id, java.time.ZoneId.of("Australia/Sydney")).first()
        assertEquals(listOf(sydney2000Ms), rows.map { it.startEpochMs })
    }

    @Test
    fun observeHourlyFromNow_excludes_the_next_local_day() = runTest {
        val dao = database.forecastDao()
        // 2026-09-22T00:30 Sydney is next local day (clock reads 19:45 on the 21st)
        val nextDay0030 = java.time.LocalDateTime.parse("2026-09-22T00:30")
            .atZone(java.time.ZoneId.of("Australia/Sydney"))
            .toInstant()
            .toEpochMilli()
        dao.putHourly(
            listOf(
                HourlyEntity(location.id, sydney2000Ms, 9.7, 0.1, 20, 51),
                HourlyEntity(location.id, nextDay0030, 9.0, 0.0, 10, 3),
            ),
        )
        val rows = repository.observeHourlyFromNow(location.id, java.time.ZoneId.of("Australia/Sydney")).first()
        assertEquals(listOf(sydney2000Ms), rows.map { it.startEpochMs })
    }

    @Test
    fun dst_gap_time_resolves_forward_and_stays_in_order() = runTest {
        // 2026-10-04 is Sydney's spring-forward day: 02:00–03:00 does not exist locally.
        val dstClock = Clock.fixed(Instant.parse("2026-10-03T14:30:00Z"), ZoneOffset.UTC)
        val dstRepository = ForecastRepository(database.forecastDao(), dstClock)
        val zone = java.time.ZoneId.of("Australia/Sydney")
        val oneAm = java.time.LocalDateTime.parse("2026-10-04T01:00").atZone(zone).toInstant().toEpochMilli()
        val twoAm = java.time.LocalDateTime.parse("2026-10-04T02:00").atZone(zone).toInstant().toEpochMilli()
        val fourAm = java.time.LocalDateTime.parse("2026-10-04T04:00").atZone(zone).toInstant().toEpochMilli()
        database.forecastDao().putHourly(
            listOf(
                HourlyEntity(location.id, oneAm, 9.0, 0.0, 10, 3),
                HourlyEntity(location.id, twoAm, 9.5, 0.0, 10, 3),
                HourlyEntity(location.id, fourAm, 10.0, 0.0, 10, 3),
            ),
        )

        val rows = dstRepository.observeHourlyFromNow(location.id, zone).first()

        assertEquals(3, rows.size)
        assertEquals(listOf(oneAm, twoAm, fourAm), rows.map { it.startEpochMs })
        assertTrue(rows.zipWithNext().all { (a, b) -> a.startEpochMs < b.startEpochMs })
    }

    private class MutableClock : Clock() {
        var now: Instant = Instant.EPOCH
        override fun instant(): Instant = now
        override fun getZone(): java.time.ZoneId = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId): Clock = object : Clock() {
            override fun instant(): Instant = this@MutableClock.now
            override fun getZone(): java.time.ZoneId = zone
            override fun withZone(zone: java.time.ZoneId): Clock = this
        }
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun hourly_window_rolls_over_at_local_midnight_while_collecting() = runTest {
        // 23:55 Sydney on the 21st
        val mutableClock = MutableClock().apply { now = Instant.parse("2026-09-21T13:55:00Z") }
        val rolling = ForecastRepository(database.forecastDao(), mutableClock)
        val sydney = java.time.ZoneId.of("Australia/Sydney")
        val lateLastHour = java.time.LocalDateTime.parse("2026-09-21T23:00").atZone(sydney).toInstant().toEpochMilli()
        val beforeMidnight = java.time.LocalDateTime.parse("2026-09-21T23:59").atZone(sydney).toInstant().toEpochMilli()
        val afterMidnight = java.time.LocalDateTime.parse("2026-09-22T00:30").atZone(sydney).toInstant().toEpochMilli()
        database.forecastDao().putHourly(
            listOf(
                HourlyEntity(location.id, lateLastHour, 9.0, 0.0, 0, 3),
                HourlyEntity(location.id, beforeMidnight, 9.1, 0.0, 0, 3),
                HourlyEntity(location.id, afterMidnight, 8.9, 0.0, 0, 3),
            ),
        )

        val emissions = mutableListOf<List<Long>>()
        val job = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            rolling.observeHourlyFromNow(location.id, sydney).collect { rows ->
                emissions += rows.map { it.startEpochMs }
            }
        }
        runCurrent()
        assertEquals("first window: $emissions", listOf(beforeMidnight), emissions.last())

        // Time passes while the app stays open: the window must re-evaluate.
        mutableClock.now = Instant.parse("2026-09-21T14:01:00Z") // 00:01 Sydney on the 22nd
        advanceTimeBy(30_001)
        runCurrent()

        assertEquals("windows seen: $emissions", listOf(afterMidnight), emissions.last())
        job.cancel()    }

    @Test
    fun hourly_mapping_uses_the_locations_zone() = runTest {
        val perthLocation = location.copy(id = "loc-2", timezone = "Australia/Perth")
        database.locationDao().insert(perthLocation)
        repository.save(perthLocation, payload(zone = "Australia/Perth"))
        val expectedMidnight = java.time.LocalDateTime.parse("2026-09-21T00:00")
            .atZone(java.time.ZoneId.of("Australia/Perth")).toInstant().toEpochMilli()
        val hourly = database.forecastDao().observeHourly(perthLocation.id, 0L).first()
        assertEquals(listOf(expectedMidnight, expectedMidnight + 20 * 3_600_000L), hourly.map { it.startEpochMs })
    }
}
