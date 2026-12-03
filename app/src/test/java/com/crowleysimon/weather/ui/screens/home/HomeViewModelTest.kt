package com.crowleysimon.weather.ui.screens.home

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.CurrentBlock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.network.HourlyBlock
import com.crowleysimon.weather.network.OpenMeteoForecast
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.FakeRefresher
import com.crowleysimon.weather.work.RefreshState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)

    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var settings: SettingsStore
    private lateinit var refresher: FakeRefresher
    private lateinit var refreshState: RefreshState

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        forecasts = ForecastRepository(database.forecastDao(), clock)
        settings = testSettingsStore(context, storeScope)
        refresher = FakeRefresher()
        refreshState = RefreshState(refresher)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
        database.close()
    }

    private fun viewModel() = HomeViewModel(locations, forecasts, settings, refreshState, clock)

    private suspend fun seedLocation(name: String = "Wollongong", latitude: Double = -34.42): String =
        locations.add(
            GeoResult(
                name = name,
                admin1 = "New South Wales",
                latitude = latitude,
                longitude = 150.89,
                timezone = "Australia/Sydney",
            ),
        )

    private fun payload(
        probabilities: List<Int?> = listOf(20),
        dailyProbabilities: List<Int> = listOf(29),
    ) = OpenMeteoForecast(
        latitude = -34.42,
        longitude = 150.89,
        utcOffsetSeconds = 36000,
        timezone = "Australia/Sydney",
        current = CurrentBlock(
            time = "2026-09-21T19:45",
            temperature2m = 9.7,
            apparentTemperature = 6.0,
            relativeHumidity2m = 81,
            precipitation = 0.0,
            weatherCode = 3,
            windSpeed10m = 19.3,
            windDirection10m = 103,
            isDay = 0,
        ),
        hourly = HourlyBlock(
            time = probabilities.indices.map { "2026-09-21T${20 + it}:00" },
            temperature2m = probabilities.map { 10.0 },
            precipitationProbability = probabilities,
            precipitation = probabilities.map { 0.1 },
            weatherCode = probabilities.map { 51 },
            isDay = probabilities.map { 0 },
        ),
        daily = DailyBlock(
            time = dailyProbabilities.indices.map { "2026-09-${21 + it}" },
            weatherCode = dailyProbabilities.map { 3 },
            temperature2mMax = dailyProbabilities.map { 19.8 },
            temperature2mMin = dailyProbabilities.map { 8.2 },
            precipitationSum = dailyProbabilities.map { 0.2 },
            precipitationProbabilityMax = dailyProbabilities,
        ),
    )

    @Test
    fun initial_state_is_unloaded() {
        // Reflection keeps this file compiling against the pre-fix tree: the
        // prover reverts production and compiles every test before running the
        // covering test.
        val getLoaded = runCatching {
            HomeUiState::class.java.getDeclaredMethod("getLoaded")
        }.getOrNull()

        assertNotNull("HomeUiState must expose whether Room has answered", getLoaded)
        assertFalse(
            "Home must not treat its initial state as an empty Room result",
            getLoaded!!.invoke(viewModel().state.value) as Boolean,
        )
    }

    @Test
    fun shows_active_location_current_conditions_and_minutes() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)
        val location = locations.get(id)!!
        forecasts.save(location, payload())

        val state = viewModel().state.first { it.current != null }

        assertEquals("Wollongong", state.location?.name)
        assertEquals(9.7, state.current!!.temperatureC, 0.001)
        assertEquals(0, state.updatedMinutes) // saved at the fixed clock instant
    }

    @Test
    fun falls_back_to_first_location_when_active_id_is_stale() = runTest {
        seedLocation("Wollongong")
        seedLocation("Canberra", latitude = -35.28)
        settings.setActiveLocationId("stale-id")

        val state = viewModel().state.first { it.location != null }

        assertEquals("Wollongong", state.location?.name)
    }

    @Test
    fun next_rain_hour_uses_the_thirty_percent_threshold() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)
        forecasts.save(locations.get(id)!!, payload(probabilities = listOf(20, 35)))

        val state = viewModel().state.first { it.nextRainHour != null }

        assertEquals(35, state.nextRainHour?.precipProbabilityPct)
    }

    @Test
    fun no_current_conditions_means_never_updated() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)

        val state = viewModel().state.first { it.location != null && it.current == null }

        assertNull(state.updatedMinutes)
    }

    @Test
    fun refresh_reports_failure_and_invokes_the_refresher() = runTest {
        refresher.result = false
        val id = seedLocation()
        settings.setActiveLocationId(id)
        val vm = viewModel()

        vm.refresh()

        val state = vm.state.first { it.refreshFailed }
        assertEquals(1, refresher.refreshAllCalls)
        assertTrue(state.refreshFailed)
    }

    @Test
    fun an_external_refresh_failure_surfaces_on_home() = runTest {
        // The Call key refreshes through the shared state, not the screen's VM.
        refresher.result = false
        val id = seedLocation()
        settings.setActiveLocationId(id)
        val vm = viewModel()

        refreshState.refreshNow()

        vm.state.first { it.refreshFailed }
        assertEquals(1, refresher.refreshAllCalls)
    }

    @Test
    fun refresh_success_clears_the_failure_flag() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)
        val vm = viewModel()

        refresher.result = false
        vm.refresh()
        vm.state.first { it.refreshFailed }

        refresher.result = true
        vm.refresh()
        vm.state.first { !it.refreshFailed && !it.loading }

        assertEquals(2, refresher.refreshAllCalls)
    }

    @Test
    fun rain_chances_come_from_today_and_the_three_days_after() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)
        forecasts.save(
            locations.get(id)!!,
            payload(dailyProbabilities = listOf(95, 10, 40, 90, 99)),
        )

        val state = viewModel().state.first { it.rainNext3DaysPct != null }

        assertEquals(95, state.rainTodayPct)
        assertEquals(90, state.rainNext3DaysPct)
    }

    @Test
    fun rain_chances_are_unknown_without_daily_data() = runTest {
        val id = seedLocation()
        settings.setActiveLocationId(id)
        forecasts.save(locations.get(id)!!, payload().copy(daily = null))

        val state = viewModel().state.first { it.current != null }

        assertNull(state.rainTodayPct)
        assertNull(state.rainNext3DaysPct)
    }

    @Test
    fun rain_chances_roll_over_at_local_midnight_while_collecting() = runTest {
        // 23:55 Sydney on the 21st.
        val mutableClock = MutableClock().apply { now = Instant.parse("2026-09-21T13:55:00Z") }
        val rollingForecasts = ForecastRepository(database.forecastDao(), mutableClock)
        val id = seedLocation()
        settings.setActiveLocationId(id)
        rollingForecasts.save(
            locations.get(id)!!,
            payload(dailyProbabilities = listOf(10, 90, 20, 30, 40)),
        )
        val vm = HomeViewModel(locations, rollingForecasts, settings, refreshState, mutableClock)

        val beforeMidnight = vm.state.first { it.rainTodayPct != null }
        assertEquals(10, beforeMidnight.rainTodayPct)
        assertEquals(90, beforeMidnight.rainNext3DaysPct)

        // The app stays open past local midnight; the ticker must re-derive the
        // windows from the clock, not keep the ones read at first collection.
        mutableClock.now = Instant.parse("2026-09-21T14:01:00Z") // 00:01 Sydney on the 22nd
        val afterMidnight = vm.state.first { it.rainTodayPct == 90 }

        assertEquals(90, afterMidnight.rainTodayPct)
        assertEquals(40, afterMidnight.rainNext3DaysPct)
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
}
