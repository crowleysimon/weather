package com.crowleysimon.weather.ui.screens.locations

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.testSettingsStore
import androidx.room.Room
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private fun viewModel() = LocationsViewModel(locations, settings)

    private fun add(name: String) = runBlocking {
        locations.add(
            GeoResult(name, "New South Wales", -34.42, 150.89, "Australia/Sydney"),
        )
    }

    @Test
    fun set_active_writes_the_settings_key() = runTest {
        val id = add("Wollongong")
        viewModel().setActive(id).join()
        assertEquals(id, settings.activeLocationId.first())
    }

    @Test
    fun deleting_the_active_location_clears_the_selection() = runTest {
        val first = add("Wollongong")
        add("Canberra")
        settings.setActiveLocationId(first)
        val vm = viewModel()

        vm.delete(first).join()

        assertNull(settings.activeLocationId.first())
        assertEquals(listOf("Canberra"), locations.observeAll().first().map { it.name })
    }

    @Test
    fun deleting_a_non_active_location_keeps_the_selection() = runTest {
        val first = add("Wollongong")
        val second = add("Canberra")
        settings.setActiveLocationId(first)
        val vm = viewModel()

        vm.delete(second).join()

        assertEquals(first, settings.activeLocationId.first())
        assertEquals(listOf("Wollongong"), locations.observeAll().first().map { it.name })
    }
}
