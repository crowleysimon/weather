package com.crowleysimon.weather.ui.screens.today

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.components.WEATHER_ICON_TAG
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TodayScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var forecasts: ForecastRepository
    private lateinit var settings: SettingsStore
    private lateinit var viewModel: TodayViewModel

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
        viewModel.viewModelScope.cancel()
        scope.cancel()
        database.close()
    }

    private fun setContent() {
        viewModel = TodayViewModel(locations, settings, forecasts)
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    TodayScreen(onClose = { }, viewModel = viewModel)
                }
            }
        }
    }

    private fun assertEventually(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text, substring = true).assertExists()
    }

    private suspend fun seed(hours: List<Long>) {
        val id = locations.add(
            GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
        )
        settings.setActiveLocationId(id)
        database.forecastDao().putHourly(
            hours.map { start ->
                HourlyEntity(
                    locationId = id,
                    startEpochMs = start,
                    temperatureC = 9.7,
                    precipMm = 0.1,
                    precipProbabilityPct = 20,
                    weatherCode = 51,
                )
            },
        )
    }

    @Test
    fun renders_remaining_hours_with_condition_and_chance() {
        runBlocking {
            // 8 pm Sydney: 9.7° with the fix's live condition code (51 → Light drizzle)
            seed(listOf(1789984800000L))
        }
        setContent()

        assertEventually("Wollongong")
        assertEventually("8 pm · 9.7° · Light drizzle · 20%")
        composeRule.onAllNodesWithTag(WEATHER_ICON_TAG, useUnmergedTree = true).assertCountEquals(1)
        composeRule.assertHintBarHidden()
    }

    @Test
    fun empty_state_when_no_remaining_hours() {
        runBlocking { seed(emptyList()) }
        setContent()

        assertEventually("No hours to show")
        composeRule.onAllNodesWithTag(WEATHER_ICON_TAG, useUnmergedTree = true).assertCountEquals(0)
        composeRule.assertHintBarHidden()
    }
}
