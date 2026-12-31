package com.crowleysimon.weather.ui.screens.home

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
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
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.work.ForecastRefresher
import com.crowleysimon.weather.work.RefreshResult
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
import org.junit.Assert.assertTrue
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
    val composeRule = createComposeRule()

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
        customRefresher: ForecastRefresher? = null,
    ) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, storeScope)
        refresher = FakeRefresher()
        viewModel = HomeViewModel(
            locations,
            forecasts,
            settings,
            RefreshState(customRefresher ?: refresher),
            clock,
        )
        val controller = AppController(navigator, cycleActiveLocation)
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    HomeScreen(navigator = navigator, controller = controller, viewModel = viewModel)
                }
            }
        }
    }

    private fun assertEventually(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText(text, substring = true)).onFirst().assertExists()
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

            assertEventually("9.7°")
            assertEventually("Overcast")
            composeRule.onNodeWithTag("weather-metrics-bar").assertIsDisplayed()
            assertEventually("Feels")
            assertEventually("6.0°")
            assertEventually("Humid")
            assertEventually("81%")
            assertEventually("Wind")
            assertEventually("19 km/h")
            assertEventually("Rain")
            assertEventually("29%")
            assertEventually("Rain possible 8 pm")
            composeRule.onNodeWithTag("weather-hourly-strip").assertIsDisplayed()
            assertEventually("1 Today")
            assertEventually("2 Week")
            assertEventually("3 Radar")
            composeRule.onAllNodes(hasText("4 Locations")).assertCountEquals(0)
            composeRule.onAllNodes(hasText("5 Settings")).assertCountEquals(0)
            composeRule.onNodeWithText("Call").assertExists()
            composeRule.onNodeWithText("Refresh").assertExists()
            composeRule.onNodeWithText("More").assertExists()
            composeRule.assertHintBarPinned(label = "Refresh")
        }
    }

    @Test
    fun header_renders_loading_bar_while_refreshing() {
        val release = CompletableDeferred<Unit>()
        runBlocking { seedWithForecast() }
        setContent(
            navigator = Navigator(),
            customRefresher = object : ForecastRefresher {
                override suspend fun refreshAll(): RefreshResult {
                    release.await()
                    return RefreshResult.SUCCESS
                }

                override suspend fun refreshOne(locationId: String): RefreshResult {
                    release.await()
                    return RefreshResult.SUCCESS
                }
            },
        )
        assertEventually("Refresh")
        viewModel.refresh()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("screen-header-loading").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("screen-header-loading").assertExists()
        release.complete(Unit)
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

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("1 Today", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("1 Today", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Loading…", substring = true).assertIsDisplayed()

        release.complete(Unit)

        assertEventually("9.7°")
        composeRule.onAllNodes(hasText("Loading…", substring = true)).assertCountEquals(0)
    }

    @Test
    fun current_conditions_show_an_icon() {
        runBlocking {
            seedWithForecast()
            setContent(Navigator())

            assertEventually("9.7°")
            // 1 hero icon + 1 hourly strip icon (seed has 1 hourly entry).
            composeRule.onAllNodesWithTag(WEATHER_ICON_TAG).assertCountEquals(2)
        }
    }

    @Test
    fun renders_rain_chances() {
        runBlocking {
            seedWithForecast()
            setContent(Navigator())

            assertEventually("Rain")
            assertEventually("29%")
        }
    }

    @Test
    fun rain_chances_are_hidden_without_daily_data() {
        runBlocking {
            seedWithForecast(daily = null)
            setContent(Navigator())

            assertEventually("9.7°")
            composeRule.onNodeWithTag("weather-metrics-bar").assertIsDisplayed()
            assertEventually("–")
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

        assertEventually("Not yet updated")
        assertEventually("No forecast yet")
    }

    @Test
    fun empty_state_prompts_to_add_a_location() {
        runBlocking {
            val navigator = Navigator()
            setContent(navigator)

            assertEventually("No saved location")
            assertEventually("Press OK to add one")
            assertEventually("1 Add location")
        }
    }

    @Test
    fun home_hints_follow_the_number_of_saved_locations() {
        runBlocking { setContent(Navigator()) }

        // No saved place: Call has no place to refresh and `#` nothing to cycle,
        // so only `* Locations` is live.
        assertEventually("No saved location")
        assertEquals(0, hintCount("hint-Call"))
        assertEquals(0, hintCount("hint-#"))
        assertEquals(1, hintCount("hint-*"))

        // One place: Call refreshes it, but `#` still has nowhere to cycle.
        runBlocking {
            locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
        }
        awaitHintCount("hint-Call", 1)
        assertEquals(0, hintCount("hint-#"))
        assertEquals(1, hintCount("hint-*"))

        // Two places: `#` becomes a live shortcut.
        runBlocking {
            locations.add(
                GeoResult("Canberra", "Australian Capital Territory", -35.28, 149.13, "Australia/Sydney"),
            )
        }
        awaitHintCount("hint-#", 1)
        assertEquals(1, hintCount("hint-Call"))
        assertEquals(1, hintCount("hint-*"))
    }

    private fun hintCount(tag: String) =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun awaitHintCount(tag: String, count: Int) {
        composeRule.waitUntil(timeoutMillis = 5_000) { hintCount(tag) == count }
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

        awaitHintCount("hint-*", 1)
        composeRule.onNodeWithTag("hint-*").performClick()
        assertEquals(Screen.HomeMore, navigator.current)
        navigator.pop()

        awaitHintCount("hint-#", 1)
        composeRule.onNodeWithTag("hint-#").performClick()
        assertEquals("the `#` tap must cycle the active location", 1, cycles)
    }

    @Test
    fun focusing_radar_hides_the_add_location_prompt() {
        runBlocking {
            setContent(Navigator())
        }
        assertEventually("Press OK to add one")

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("2 Radar")),
            useUnmergedTree = true,
        ).assertIsSelected()
        composeRule.onAllNodes(hasText("Press OK to add one")).assertCountEquals(0)
    }

    @Test
    fun shrinking_the_menu_clamps_the_selected_row() {
        runBlocking {
            seedWithForecast()
            val navigator = Navigator()
            setContent(navigator)
            assertEventually("3 Radar")

            repeat(2) {
                composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            }
            composeRule.waitForIdle()
            composeRule.onNode(
                isSelected() and hasAnyDescendant(hasText("3 Radar")),
                useUnmergedTree = true,
            ).assertIsSelected()

            // Removing the last place swaps Today/Week for the Add row, so the
            // three-row menu becomes two and the remembered index 2 is past the
            // end. Without a clamp no row is selected and OK does nothing.
            locations.delete(locations.observeAll().first().single().id)
            assertEventually("1 Add location")
            composeRule.waitForIdle()

            composeRule.onNode(
                isSelected() and hasAnyDescendant(hasText("2 Radar")),
                useUnmergedTree = true,
            ).assertIsSelected()

            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitUntil(timeoutMillis = 2_000) { navigator.current == Screen.Radar }
            assertEquals(Screen.Radar, navigator.current)
        }
    }

    /**
     * A taller conditions block is list content: adding the next-rain line pushes
     * every row down without changing the menu, so neither DpadList's selected
     * index/items-size effect nor Home's screens-size trim used to re-reveal the
     * selected row. Radar is the last row, so it is the row that fell under the
     * pinned hint bar. The larger font makes the block overflow at the 320 × 620
     * proof viewport; the geometry under test is still the header growth, not type.
     */
    @Test
    @Config(qualifiers = "w320dp-h620dp", fontScale = 1.5f)
    fun growing_the_conditions_block_keeps_the_selected_radar_row_visible() {
        runBlocking { seedWithForecast(hourlyRainProbability = 10) }
        setContent(Navigator())
        assertEventually("9.7°")
        assertEventually("29%")
        composeRule.onAllNodes(hasText("Rain possible", substring = true)).assertCountEquals(0)

        repeat(2) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.waitForIdle()
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("3 Radar")),
            useUnmergedTree = true,
        ).assertIsSelected().assertIsDisplayed()

        // The active location refreshes and the block gains its next-rain line
        // while Radar stays selected.
        runBlocking {
            seedWithForecast(
                hourlyRainProbability = 35,
                locationId = locations.observeAll().first().single().id,
            )
        }
        assertEventually("Rain possible 8 pm")

        composeRule.waitUntil(timeoutMillis = 5_000) { radarRowFitsInsideTheList() }
        assertTrue(
            "the selected Radar row must stay fully above the pinned hint bar",
            radarRowFitsInsideTheList(),
        )
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("3 Radar")),
            useUnmergedTree = true,
        ).assertIsSelected().assertIsDisplayed()
    }

    /**
     * The selected Radar row's bounds against the list viewport, not the root:
     * the hint bar is outside the list, so a row under the bar is still inside the
     * root and would pass a root-bounds check.
     */
    private fun radarRowFitsInsideTheList(): Boolean = runCatching {
        // Unclipped, because a row clipped by the lazy list reports the clipped
        // edge as its bottom and would pass against the viewport bounds.
        val viewport = composeRule.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val row = composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("3 Radar")),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot()
        row.top >= viewport.top && row.bottom <= viewport.bottom + 1.dp
    }.getOrDefault(false)

    @Test
    fun empty_state_menu_has_no_rows_that_lead_to_an_empty_screen() {
        runBlocking {
            val navigator = Navigator()
            setContent(navigator)

            assertEventually("No saved location")
            // Today and Week would only show "No hours to show" / "No forecast yet";
            // they must stay out of the menu until a location exists.
            composeRule.onAllNodes(hasText("Today", substring = true)).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Week", substring = true)).assertCountEquals(0)

            val actionableRows = listOf(
                "1 Add location" to Screen.AddLocation,
                "2 Radar" to Screen.Radar,
            )
            actionableRows.forEach { (label, screen) ->
                composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
                assertEquals(screen, navigator.current)
                navigator.pop()
            }
        }
    }

    @Test
    fun the_call_hint_has_a_touch_path_to_refresh() {
        runBlocking { seedWithForecast() }
        setContent(Navigator())

        assertEventually("Refresh")
        composeRule.onNodeWithText("Refresh").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls == 1 }
    }

    @Test
    fun digit_three_opens_radar() {
        runBlocking {
            seedWithForecast()
            val navigator = Navigator()
            setContent(navigator)
            assertEventually("3 Radar")

            composeRule.onRoot().performKeyInput { pressKey(Key.Three) }

            composeRule.waitUntil(timeoutMillis = 2_000) { navigator.current == Screen.Radar }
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
