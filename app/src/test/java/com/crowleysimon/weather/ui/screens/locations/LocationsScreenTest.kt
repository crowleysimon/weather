package com.crowleysimon.weather.ui.screens.locations

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.robots.locations.LocationsScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.HardwareKey
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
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
    val compose = ScreenTestHarness()

    private val screen = LocationsScreenRobot(compose)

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
        screen.show(viewModel, navigator, controller)
    }

    @Test
    fun renders_numbered_rows_and_add_row() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        screen.assertLocationRow("1 Wollongong, New South Wales")
        screen.assertLocationRow("2 Canberra, Australian Capital Territory")
        screen.assertAddLocationRow()
        screen.assertEmptyStateAbsent()
        screen.assertMoreHintExists()
        screen.assertCloseHintAbsent()
        screen.assertMoreHintPinned()
    }

    @Test
    fun the_empty_state_hides_the_hint_bar() {
        runBlocking { locations.observeAll().first().forEach { locations.delete(it.id) } }
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        screen.assertAddLocationRow()

        screen.assertHintBarHidden()
        screen.assertMoreHintAbsent()
    }

    @Test
    fun down_to_the_add_row_hides_the_more_hint_and_the_saved_row_still_sets_active() {
        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        runBlocking { locations.delete(canberra.id) }
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        screen.assertLocationRow("1 Wollongong, New South Wales")

        screen.assertMoreHintExists()

        screen.moveDown()

        screen.assertHintBarHidden()
        screen.assertMoreHintAbsent()

        screen.moveUp()
        screen.selectFocusedRow()

        val wollongong = runBlocking { locations.observeAll().first().first { it.name == "Wollongong" } }
        screen.awaitActiveLocation(wollongong.id) {
            runBlocking { settings.activeLocationId.first() }
        }
        assertEquals(wollongong.id, runBlocking { settings.activeLocationId.first() })
    }

    @Test
    fun ok_on_second_row_sets_it_active() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        screen.assertLocationRow("2 Canberra, Australian Capital Territory")

        screen.moveDown()
        screen.selectFocusedRow()

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        screen.awaitActiveLocation(canberra.id) {
            runBlocking { settings.activeLocationId.first() }
        }
        assertEquals(canberra.id, runBlocking { settings.activeLocationId.first() })
    }

    @Test
    fun tapping_a_location_row_activates_it() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        screen.assertLocationRow("2 Canberra, Australian Capital Territory")

        screen.clickLocationRow("2 Canberra, Australian Capital Territory")

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        screen.awaitActiveLocation(canberra.id) {
            runBlocking { settings.activeLocationId.first() }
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
        screen.assertLocationRow("2 Canberra, Australian Capital Territory")
        screen.moveDown()

        screen.clickMoreHint()

        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        assertEquals(Screen.LocationsMore(canberra.id), navigator.current)
    }

    @Test
    fun star_opens_the_more_screen_for_the_selected_row() {
        val navigator = Navigator()
        val controller = AppController(navigator, cycleActiveLocation = { true })
        setContent(navigator, controller)
        screen.assertLocationRow("1 Wollongong, New South Wales")

        controller.handleKey(HardwareKey.Star)

        val wollongong = runBlocking { locations.observeAll().first().first { it.name == "Wollongong" } }
        assertEquals(Screen.LocationsMore(wollongong.id), navigator.current)
    }

    @Test
    fun active_marker_falls_back_to_first_place_when_no_explicit_active_id() {
        setContent(Navigator(), AppController(Navigator(), cycleActiveLocation = { true }))
        // No activeLocationId set — the first saved place is the effective active one.
        screen.assertLocationRow("1 Wollongong, New South Wales · Active")
        screen.assertActiveMarkerOnlyOnFirstRow()

        // Explicitly activate Canberra, then delete it; the marker should move to the new first.
        val canberra = runBlocking { locations.observeAll().first().first { it.name == "Canberra" } }
        runBlocking { settings.setActiveLocationId(canberra.id) }
        screen.assertLocationRow("2 Canberra, Australian Capital Territory · Active")

        runBlocking { viewModel.delete(canberra.id).join() }

        screen.assertLocationRow("1 Wollongong, New South Wales · Active")
        screen.assertLocationAbsent("Canberra")
    }
}
