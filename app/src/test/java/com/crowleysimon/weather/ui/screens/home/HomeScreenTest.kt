package com.crowleysimon.weather.ui.screens.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.CurrentBlock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.network.HourlyBlock
import com.crowleysimon.weather.network.OpenMeteoForecast
import com.crowleysimon.weather.testing.FakeRefresher
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.home.HomeScreenRobot
import com.crowleysimon.weather.work.RefreshState
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.components.WEATHER_ICON_TAG
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class HomeScreenTest {
    @get:Rule
    val screen = ScreenTestHarness()

    private val home = HomeScreenRobot(screen)

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)

    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var refresher: FakeRefresher
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        forecasts = ForecastRepository(database.forecastDao(), clock)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        storeScope.cancel()
        database.close()
    }

    private fun setContent(
        navigator: Navigator,
        cycleActiveLocation: () -> Boolean = { true },
    ) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, storeScope)
        refresher = FakeRefresher()
        viewModel = HomeViewModel(locations, forecasts, settings, RefreshState(refresher), clock)
        val controller = AppController(navigator, cycleActiveLocation)
        screen.setContent {
            WeatherTheme {
                ScreenHost {
                    HomeScreen(navigator = navigator, controller = controller, viewModel = viewModel)
                }
            }
        }
    }

    private suspend fun seedWithForecast(
        daily: DailyBlock? = DailyBlock(
            time = listOf("2026-09-21", "2026-09-22", "2026-09-23", "2026-09-24"),
            weatherCode = listOf(3, 61, 3, 80),
            temperature2mMax = listOf(19.8, 21.0, 18.5, 22.1),
            temperature2mMin = listOf(8.2, 9.0, 7.5, 10.0),
            precipitationSum = listOf(0.2, 4.0, 0.0, 8.2),
            precipitationProbabilityMax = listOf(29, 10, 40, 90),
        ),
        hourlyRainProbability: Int = 35,
        locationId: String? = null,
    ) {
        val id = locationId ?: locations.add(
            GeoResult(
                name = "Wollongong",
                admin1 = "New South Wales",
                latitude = -34.42,
                longitude = 150.89,
                timezone = "Australia/Sydney",
            ),
        )
        forecasts.save(
            locations.get(id)!!,
            OpenMeteoForecast(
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
                    time = listOf("2026-09-21T20:00"),
                    temperature2m = listOf(9.7),
                    precipitationProbability = listOf(hourlyRainProbability),
                    precipitation = listOf(0.1),
                    weatherCode = listOf(51),
                    isDay = listOf(0),
                ),
                daily = daily,
            ),
        )
    }

    @Test
    fun renders_current_conditions_and_rows() {
        runBlocking {
            seedWithForecast()
            setContent(Navigator())

            home.awaitText("9.7°")
            home.awaitText("Overcast")
            home.awaitText("Feels like 6.0°")
            home.awaitText("Humidity 81%")
            home.awaitText("Wind 19 km/h · ESE")
            home.awaitText("Rain possible 8 pm")
            home.awaitText("1 Today")
            home.awaitText("5 Settings")
            home.assertTextExists("Call")
            home.assertTextExists("Refresh")
            home.assertHintBarPinned("Refresh")
        }
    }

    @Test
    fun navigation_rows_are_available_while_the_forecast_is_still_loading() {
        runBlocking {
            locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
        }
        // The location is in Room, but none of the three forecast reads answer yet.
        val release = CompletableDeferred<Unit>()
        forecasts = ForecastRepository(HeldForecastDao(release, clock.millis()), clock)
        setContent(Navigator())

        home.awaitText("1 Today")
        home.assertTextDisplayed("1 Today", substring = true)
        home.assertTextDisplayed("Loading…", substring = true)

        release.complete(Unit)

        home.awaitText("9.7°")
        home.assertTextCount("Loading…", expected = 0, substring = true)
    }

    @Test
    fun current_conditions_show_an_icon() {
        runBlocking {
            seedWithForecast()
            setContent(Navigator())

            home.awaitText("9.7°")
            home.assertTagCount(WEATHER_ICON_TAG, expected = 1)
        }
    }

    @Test
    fun renders_rain_chances() {
        runBlocking {
            seedWithForecast()
            setContent(Navigator())

            home.awaitText("Rain today 29%")
            home.awaitText("Rain next 3 days 90%")
        }
    }

    @Test
    fun rain_chances_are_hidden_without_daily_data() {
        runBlocking {
            seedWithForecast(daily = null)
            setContent(Navigator())

            home.awaitText("9.7°")
            home.assertTextCount("Rain today", expected = 0, substring = true)
            home.assertTextCount("Rain next 3 days", expected = 0, substring = true)
        }
    }

    @Test
    fun location_without_forecast_shows_the_never_updated_state() {
        runBlocking {
            locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
        }
        setContent(Navigator())

        home.awaitText("Not yet updated")
        home.awaitText("No forecast yet")
    }

    @Test
    fun empty_state_prompts_to_add_a_location() {
        runBlocking {
            val navigator = Navigator()
            setContent(navigator)

            home.awaitText("No saved location")
            home.awaitText("Press OK to add one")
            home.awaitText("1 Add location")
        }
    }

    @Test
    fun home_hints_follow_the_number_of_saved_locations() {
        runBlocking { setContent(Navigator()) }

        // No saved place: Call has no place to refresh and `#` nothing to cycle,
        // so only `* Locations` is live.
        home.awaitText("No saved location")
        home.assertTagCount("hint-Call", expected = 0)
        home.assertTagCount("hint-#", expected = 0)
        home.assertTagCount("hint-*", expected = 1)

        // One place: Call refreshes it, but `#` still has nowhere to cycle.
        runBlocking {
            locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
        }
        home.awaitTagCount("hint-Call", expected = 1)
        home.assertTagCount("hint-#", expected = 0)
        home.assertTagCount("hint-*", expected = 1)

        // Two places: `#` becomes a live shortcut.
        runBlocking {
            locations.add(
                GeoResult("Canberra", "Australian Capital Territory", -35.28, 149.13, "Australia/Sydney"),
            )
        }
        home.awaitTagCount("hint-#", expected = 1)
        home.assertTagCount("hint-Call", expected = 1)
        home.assertTagCount("hint-*", expected = 1)
    }

    /**
     * Family §1: a displayed hint must stay tappable, and its tap is the touch
     * route to the same action the key runs. `*` opens Locations at any count;
     * `#` cycles only once there are two places to cycle between.
     */
    @Test
    fun location_hints_have_touch_paths_to_the_same_actions() {
        var cycles = 0
        runBlocking {
            locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
            locations.add(
                GeoResult("Canberra", "Australian Capital Territory", -35.28, 149.13, "Australia/Sydney"),
            )
        }
        val navigator = Navigator()
        setContent(navigator, cycleActiveLocation = { cycles++; true })

        home.awaitTagCount("hint-*", expected = 1)
        home.clickTag("hint-*")
        assertEquals(Screen.Locations, navigator.current)
        navigator.pop()

        home.awaitTagCount("hint-#", expected = 1)
        home.clickTag("hint-#")
        assertEquals("the `#` tap must cycle the active location", 1, cycles)
    }

    @Test
    fun focusing_settings_hides_the_add_location_prompt() {
        runBlocking {
            setContent(Navigator())
        }
        home.awaitText("Press OK to add one")

        home.pressDown(times = 3)
        home.waitForIdle()

        home.assertSelectedRow("4 Settings")
        home.assertTextCount("Press OK to add one", expected = 0)
    }

    @Test
    fun shrinking_the_menu_clamps_the_selected_row() {
        runBlocking {
            seedWithForecast()
            val navigator = Navigator()
            setContent(navigator)
            home.awaitText("5 Settings")

            home.pressDown(times = 4)
            home.waitForIdle()
            home.assertSelectedRow("5 Settings")

            // Removing the last place swaps Today/Week for the Add row, so the
            // five-row menu becomes four and the remembered index 4 is past the
            // end. Without a clamp no row is selected and OK does nothing.
            locations.delete(locations.observeAll().first().single().id)
            home.awaitText("1 Add location")
            home.waitForIdle()

            home.assertSelectedRow("4 Settings")

            home.pressOk()
            home.waitUntil(timeoutMillis = 2_000) { navigator.current == Screen.Settings }
            assertEquals(Screen.Settings, navigator.current)
        }
    }

    /**
     * A taller conditions block is list content: adding the next-rain line pushes
     * every row down without changing the menu, so neither DpadList's selected
     * index/items-size effect nor Home's screens-size trim used to re-reveal the
     * selected row. Settings is the last row, so it is the row that fell under the
     * pinned hint bar. The larger font makes the block overflow at the 320 × 620
     * proof viewport; the geometry under test is still the header growth, not type.
     */
    @Test
    @Config(qualifiers = "w320dp-h620dp", fontScale = 1.5f)
    fun growing_the_conditions_block_keeps_the_selected_settings_row_visible() {
        runBlocking { seedWithForecast(hourlyRainProbability = 10) }
        setContent(Navigator())
        home.awaitText("9.7°")
        home.awaitText("Rain today 29%")
        home.assertTextCount("Rain possible", expected = 0, substring = true)

        home.pressDown(times = 4)
        home.waitForIdle()
        home.assertSelectedRow("5 Settings", displayed = true)

        // The active location refreshes and the block gains its next-rain line
        // while Settings stays selected.
        runBlocking {
            seedWithForecast(
                hourlyRainProbability = 35,
                locationId = locations.observeAll().first().single().id,
            )
        }
        home.awaitText("Rain possible 8 pm")

        home.awaitSettingsRowInsideList()
        home.assertSettingsRowInsideList()
        home.assertSelectedRow("5 Settings", displayed = true)
    }

    @Test
    fun empty_state_menu_has_no_rows_that_lead_to_an_empty_screen() {
        runBlocking {
            val navigator = Navigator()
            setContent(navigator)

            home.awaitText("No saved location")
            // Today and Week would only show "No hours to show" / "No forecast yet";
            // they must stay out of the menu until a location exists.
            home.assertTextCount("Today", expected = 0, substring = true)
            home.assertTextCount("Week", expected = 0, substring = true)

            val actionableRows = listOf(
                "1 Add location" to Screen.AddLocation,
                "2 Radar" to Screen.Radar,
                "3 Locations" to Screen.Locations,
                "4 Settings" to Screen.Settings,
            )
            actionableRows.forEach { (label, screen) ->
                home.clickDisplayedText(label)
                assertEquals(screen, navigator.current)
                navigator.pop()
            }
        }
    }

    @Test
    fun the_call_hint_has_a_touch_path_to_refresh() {
        runBlocking { seedWithForecast() }
        setContent(Navigator())

        home.awaitText("Refresh")
        home.clickText("Refresh")

        home.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls == 1 }
    }

    @Test
    fun digit_three_opens_radar() {
        runBlocking {
            seedWithForecast()
            val navigator = Navigator()
            setContent(navigator)
            home.awaitText("3 Radar")

            home.pressThree()

            home.waitUntil(timeoutMillis = 2_000) { navigator.current == Screen.Radar }
            assertEquals(Screen.Radar, navigator.current)
        }
    }

    /** Holds every forecast read until the test releases them, like a slow Room query. */
    private class HeldForecastDao(
        private val release: CompletableDeferred<Unit>,
        private val updatedAt: Long,
    ) : ForecastDao {
        override fun observeCurrent(locationId: String): Flow<CurrentEntity?> = flow {
            release.await()
            emit(
                CurrentEntity(
                    locationId = locationId,
                    temperatureC = 9.7,
                    apparentC = 6.0,
                    humidityPct = 81,
                    windKph = 19.3,
                    windDirectionDeg = 103,
                    precipMm = 0.0,
                    weatherCode = 3,
                    observedAt = updatedAt,
                    updatedAt = updatedAt,
                    isDay = false,
                ),
            )
        }

        override fun observeHourly(locationId: String, fromMs: Long): Flow<List<HourlyEntity>> =
            flow {
                release.await()
                emit(emptyList<HourlyEntity>())
            }

        override fun observeDaily(locationId: String): Flow<List<DailyEntity>> = flow {
            release.await()
            emit(emptyList<DailyEntity>())
        }

        override suspend fun isActiveLocation(locationId: String): Boolean = true

        override suspend fun putCurrent(current: CurrentEntity) = Unit

        override suspend fun putHourly(rows: List<HourlyEntity>) = Unit

        override suspend fun putDaily(rows: List<DailyEntity>) = Unit

        override suspend fun pruneHourly(locationId: String, beforeMs: Long) = Unit

        override suspend fun pruneHourlyFrom(locationId: String, fromMs: Long) = Unit

        override suspend fun pruneDaily(locationId: String, beforeMs: Long) = Unit

        override suspend fun deleteCurrentFor(locationId: String) = Unit

        override suspend fun deleteHourlyFor(locationId: String) = Unit

        override suspend fun deleteDailyFor(locationId: String) = Unit
    }
}
