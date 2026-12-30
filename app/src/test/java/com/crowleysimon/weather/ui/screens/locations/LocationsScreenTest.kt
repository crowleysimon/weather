package com.crowleysimon.weather.ui.screens.locations

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.HardwareKey
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore
    private lateinit var viewModel: LocationsViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        settings = testSettingsStore(context, scope)
        runBlocking {
            locations.add(GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"))
            locations.add(GeoResult("Canberra", "Australian Capital Territory", -35.28, 149.13, "Australia/Sydney"))
        }
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        scope.cancel()
        database.close()
    }

    private fun setContent(navigator: Navigator, controller: AppController) {
        viewModel = LocationsViewModel(locations, settings)
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    LocationsScreen(
                        navigator = navigator,
                        controller = controller,
                        onAdd = { navigator.push(Screen.AddLocation) },
                        onClose = {},
                        viewModel = viewModel,
                    )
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

    @Test
    fun renders_numbered_rows_and_add_row() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        assertEventually("1 Wollongong, New South Wales")
        assertEventually("2 Canberra, Australian Capital Territory")
        assertEventually("Add location")
        composeRule.onAllNodesWithText("No saved locations").assertCountEquals(0)
        composeRule.onNodeWithText("More").assertExists()
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        composeRule.assertHintBarPinned("More")
    }

    @Test
    fun the_empty_state_hides_the_hint_bar() {
        runBlocking { locations.observeAll().first().forEach { locations.delete(it.id) } }
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        assertEventually("Add location")

        composeRule.assertHintBarHidden()
        composeRule.onAllNodesWithText("More").assertCountEquals(0)
    }

    @Test
    fun down_to_the_add_row_hides_the_more_hint_and_the_saved_row_still_sets_active() {
        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        runBlocking { locations.delete(canberra.id) }
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        assertEventually("1 Wollongong, New South Wales")

        composeRule.onNodeWithText("More").assertExists()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.assertHintBarHidden()
        composeRule.onAllNodesWithText("More").assertCountEquals(0)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        val wollongong = runBlocking { locations.observeAll().first().first { it.name == "Wollongong" } }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onRoot().assertExists()
            runBlocking { settings.activeLocationId.first() == wollongong.id }
        }
        assertEquals(wollongong.id, runBlocking { settings.activeLocationId.first() })
    }

    @Test
    fun ok_on_second_row_sets_it_active() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        assertEventually("2 Canberra, Australian Capital Territory")

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            composeRule.onRoot().assertExists()
            runBlocking { settings.activeLocationId.first() == canberra.id }
        }
        assertEquals(canberra.id, runBlocking { settings.activeLocationId.first() })
    }

    @Test
    fun tapping_a_location_row_activates_it() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        assertEventually("2 Canberra, Australian Capital Territory")

        composeRule.onNodeWithText("2 Canberra, Australian Capital Territory").performClick()

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onRoot().assertExists()
            runBlocking { settings.activeLocationId.first() == canberra.id }
        }
        assertEquals(canberra.id, runBlocking { settings.activeLocationId.first() })
    }

    /**
     * ...and the `* · More` hint opens the more screen for the highlighted row, which is
     * how a touch-only user reaches Delete. Both hints are asserted here as actions
     * rather than as labels, because a label renders the same either way.
     */
    @Test
    fun the_more_hint_opens_the_more_screen_for_the_selected_row() {
        val navigator = Navigator()
        val controller = AppController(navigator, cycleActiveLocation = { true })
        setContent(navigator, controller)
        assertEventually("2 Canberra, Australian Capital Territory")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithText("More").performClick()

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        assertEquals(Screen.LocationsMore(canberra.id), navigator.current)
    }

    @Test
    fun star_opens_the_more_screen_for_the_selected_row() {
        val navigator = Navigator()
        val controller = AppController(navigator, cycleActiveLocation = { true })
        setContent(navigator, controller)
        assertEventually("1 Wollongong, New South Wales")

        controller.handleKey(HardwareKey.Star)

        val wollongong = runBlocking { locations.observeAll().first().first { it.name == "Wollongong" } }
        assertEquals(Screen.LocationsMore(wollongong.id), navigator.current)
    }

    @Test
    fun active_marker_falls_back_to_first_place_when_no_explicit_active_id() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        // No activeLocationId set — the first saved place is the effective active one.
        assertEventually("1 Wollongong, New South Wales · Active")
        composeRule.onAllNodesWithText("2 Canberra, Australian Capital Territory · Active").assertCountEquals(0)

        // Explicitly activate Canberra, then delete it; the marker should move to the new first.
        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        runBlocking { settings.setActiveLocationId(canberra.id) }
        assertEventually("2 Canberra, Australian Capital Territory · Active")

        runBlocking { viewModel.delete(canberra.id).join() }

        assertEventually("1 Wollongong, New South Wales · Active")
        composeRule.onAllNodesWithText("Canberra", substring = true).assertCountEquals(0)
    }
}
