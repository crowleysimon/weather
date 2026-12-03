package com.crowleysimon.weather.ui.screens.week

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class WeekScreenTest {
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
    private lateinit var viewModel: WeekViewModel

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
        viewModel = WeekViewModel(locations, settings, forecasts, clock)
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    WeekScreen(onClose = { }, viewModel = viewModel)
                }
            }
        }
    }

    private fun assertEventually(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText(text, substring = true))[0].assertExists()
    }

    @Test
    fun renders_seven_days_with_today_first_and_rain_callouts() {
        runBlocking {
            val id = locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
            settings.setActiveLocationId(id)
            val zone = java.time.ZoneId.of("Australia/Sydney")
            database.forecastDao().putDaily(
                (21..27).map { day ->
                    DailyEntity(
                        locationId = id,
                        dateEpochMs = java.time.LocalDate.parse("2026-09-$day")
                            .atStartOfDay(zone).toInstant().toEpochMilli(),
                        tempMinC = 8.2,
                        tempMaxC = 19.8,
                        precipMm = if (day == 23) 0.9 else 0.0,
                        precipProbabilityMaxPct = if (day == 23) 30 else 5,
                        weatherCode = if (day == 23) 51 else 3,
                    )
                },
            )
        }
        setContent()

        assertEventually("Today · 20°/8°")
        assertEventually("Wed · 20°/8°")
        assertEventually("30% · 0.9 mm · Light drizzle")
        assertEventually("5% · 0.0 mm · Overcast")
        composeRule.onAllNodesWithTag(WEATHER_ICON_TAG, useUnmergedTree = true).assertCountEquals(7)
        composeRule.assertHintBarHidden()
    }

    @Test
    fun empty_state_without_data() {
        runBlocking {
            val id = locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
            settings.setActiveLocationId(id)
        }
        setContent()

        assertEventually("No forecast yet")
        composeRule.onAllNodesWithTag(WEATHER_ICON_TAG, useUnmergedTree = true).assertCountEquals(0)
        composeRule.assertHintBarHidden()
    }
}
