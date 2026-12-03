package com.crowleysimon.weather.ui.screens.week

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A Clock whose instant can be moved, so a test can cross local midnight. */
internal class MovableClock(private var millis: Long) : Clock() {
    fun set(value: Long) {
        millis = value
    }

    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = Instant.ofEpochMilli(millis)
    override fun millis(): Long = millis
}

/**
 * The week screen highlights "today" from todayStartMs. That value used to be
 * derived once, when the active location arrived, so a screen left open across
 * local midnight carried on highlighting yesterday.
 *
 * The existing WeekViewModelTest pins a fixed clock, which is precisely why
 * that went unnoticed: with time frozen there is no midnight to cross. These
 * cases move the clock while the screen stays open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WeekTodayHighlightTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = MovableClock(Instant.parse("2026-09-21T09:45:00Z").toEpochMilli())
    private val zone = "Australia/Sydney"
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

    private fun localDayStart(date: String): Long =
        LocalDate.parse(date).atStartOfDay(ZoneId.of(zone)).toInstant().toEpochMilli()

    private suspend fun seed() {
        val id = locations.add(GeoResult("Wollongong", "New South Wales", -34.42, 150.89, zone))
        settings.setActiveLocationId(id)
        database.forecastDao().putDaily(
            (21..27).map { day ->
                DailyEntity(
                    locationId = id,
                    dateEpochMs = localDayStart("2026-09-$day"),
                    tempMinC = 8.2,
                    tempMaxC = 19.8,
                    precipMm = 0.0,
                    precipProbabilityMaxPct = 5,
                    weatherCode = 3,
                )
            },
        )
    }

    @Test
    fun `today highlight follows the clock across local midnight`() = runTest {
        seed()
        val vm = WeekViewModel(locations, settings, forecasts, clock)

        // stateIn is WhileSubscribed, so a collector has to be live for the
        // upstream ticker to run at all. That collector stands in for the
        // screen staying open.
        val job = launch { vm.state.collect {} }
        runCurrent()

        // The active location arrives via a DataStore read on the IO
        // dispatcher, so the first state can legitimately be the "no location
        // yet" one -- todayStartMs is null until a location is known. Reading
        // it straight after runCurrent() passed in isolation and failed in the
        // full suite, purely on how loaded the machine was.
        assertEquals(localDayStart("2026-09-21"), awaitTodayStart(vm))

        // The day rolls over while the screen is still open. Only the clock
        // moves: the location flow has nothing new to emit, so if todayStart
        // is still yesterday's, nothing is re-deriving it.
        clock.set(Instant.parse("2026-09-22T09:45:00Z").toEpochMilli())
        advanceTimeBy(61_000L)
        runCurrent()

        assertEquals(localDayStart("2026-09-22"), awaitTodayStart(vm))
        job.cancel()
    }

    @Test
    fun hidesDaysBeforeTodayWhenLocalDayRollsOver() = runTest {
        seed()
        val vm = WeekViewModel(locations, settings, forecasts, clock)

        val job = launch { vm.state.collect {} }
        runCurrent()
        assertEquals(localDayStart("2026-09-21"), awaitTodayStart(vm))

        // The day rolls over while the screen stays open. The rows in the store
        // still start at yesterday until a refresh prunes them, but the week the
        // screen renders must start at today.
        clock.set(Instant.parse("2026-09-22T09:45:00Z").toEpochMilli())
        advanceTimeBy(61_000L)
        runCurrent()

        val todayStartMs = awaitTodayStart(vm)
        val state = vm.state.value
        assertEquals(localDayStart("2026-09-22"), state.days.first().dateEpochMs)
        assertTrue(state.days.none { it.dateEpochMs < todayStartMs })

        job.cancel()
    }

    /**
     * Waits for the location to resolve, so what the assertions check is the day
     * boundary rather than how quickly a DataStore read completed.
     */
    private suspend fun TestScope.awaitTodayStart(vm: WeekViewModel): Long {
        repeat(200) {
            runCurrent()
            vm.state.value.todayStartMs?.let { return it }
            delay(50)
        }
        error("the active location never resolved, so todayStartMs stayed null")
    }
}
