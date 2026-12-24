package com.crowleysimon.weather.ui.screens.addlocation

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.PlaceSearch
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.FakeRefresher
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.work.RefreshState
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddLocationViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore
    private lateinit var refresher: FakeRefresher

    private val results = listOf(
        GeoResult("Wollongong", "New South Wales", -34.424, 150.89345, "Australia/Sydney"),
        GeoResult("Wollongong city centre", "New South Wales", -34.4279, 150.89268, "Australia/Sydney"),
    )
    private var searchCalls = 0
    private var failNext = false

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        settings = testSettingsStore(context, scope)
        refresher = FakeRefresher()
        searchCalls = 0
        failNext = false
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private fun viewModel(refreshState: RefreshState = RefreshState(refresher)) = AddLocationViewModel(
        places = PlaceSearch { query ->
            searchCalls++
            if (failNext) throw IOException("no network")
            if (query.isBlank()) emptyList() else results
        },
        locations = locations,
        settings = settings,
        refreshState = refreshState,
    )

    @Test
    fun typing_debounces_to_a_single_search() = runTest {
        val vm = viewModel()
        vm.onQueryChange("w")
        vm.onQueryChange("wo")
        vm.onQueryChange("wol")

        advanceTimeBy(400)
        runCurrent()

        assertEquals(1, searchCalls)
        assertEquals(2, vm.state.first().results.size)
        assertFalse(vm.state.first().searching)
    }

    @Test
    fun blank_query_clears_results_without_searching() = runTest {
        val vm = viewModel()
        vm.onQueryChange("wollongong")
        advanceTimeBy(400)
        runCurrent()
        assertTrue(vm.state.first().results.isNotEmpty())

        vm.onQueryChange("")
        runCurrent()

        assertTrue(vm.state.first().results.isEmpty())
        assertEquals(1, searchCalls)
    }

    @Test
    fun search_failure_sets_the_error_flag() = runTest {
        failNext = true
        val vm = viewModel()
        vm.onQueryChange("wollongong")
        advanceTimeBy(400)
        runCurrent()

        assertTrue(vm.state.first().error)
        assertTrue(vm.state.first().results.isEmpty())
    }

    /**
     * 0004: while the debounce is pending no request has started, so the screen
     * must say "Searching…" — not "No places found" (non-blank query, no rows,
     * not searching) and not the previous query's "Search failed".
     */
    @Test
    fun a_new_query_shows_searching_and_clears_the_old_error_during_the_debounce() = runTest {
        failNext = true
        val vm = viewModel().apply { debounceMs = 300 }
        vm.onQueryChange("wollongong")
        advanceTimeBy(400)
        runCurrent()
        assertTrue("precondition: the first search must have failed", vm.state.first().error)
        assertEquals(1, searchCalls)

        failNext = false
        vm.onQueryChange("wollongong n")
        runCurrent()

        val waiting = vm.state.first()
        assertEquals("the new request has not started yet", 1, searchCalls)
        assertTrue("Searching… must show during the debounce", waiting.searching)
        assertFalse("Search failed must clear as soon as the query changes", waiting.error)
        assertFalse(
            "No places found must not show during the debounce",
            !waiting.searching && waiting.query.isNotBlank() && waiting.results.isEmpty(),
        )

        advanceTimeBy(400)
        runCurrent()

        assertEquals(2, searchCalls)
        assertFalse(vm.state.first().error)
        assertEquals(2, vm.state.first().results.size)
    }

    @Test
    fun cancelling_a_search_does_not_leave_a_stale_error_state() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val vm = AddLocationViewModel(
            places = PlaceSearch { gate.await(); results },
            locations = locations,
            settings = settings,
            refreshState = RefreshState(refresher),
        )
        vm.onQueryChange("wollongong")
        advanceTimeBy(400)
        runCurrent()

        // A new query cancels the in-flight search while a second is in flight;
        // the cancellation must propagate, not surface as "Search failed".
        vm.onQueryChange("wollongong n")
        advanceTimeBy(400)
        runCurrent()

        assertFalse("cancellation leaked as an error", vm.state.first().error)
    }

    @Test
    fun save_inserts_the_location_and_activates_it() = runTest {
        val vm = viewModel()

        vm.save(results[0]).join()

        val saved = locations.observeAll().first()
        assertEquals(listOf("Wollongong"), saved.map { it.name })
        assertEquals(saved[0].id, settings.activeLocationId.first())
    }

    @Test
    fun save_also_refreshes_the_new_location_so_home_has_data() = runTest {
        val vm = viewModel()

        vm.save(results[0]).join()

        assertEquals(
            "the new row must be fetched, not just inserted",
            settings.activeLocationId.first(),
            refresher.lastRefreshedId,
        )
    }

    /**
     * 0004/0005: the same place found again must not consume a second slot. The
     * seeded row and the search result carry Open-Meteo's exact coordinates for the
     * town, so saving the result has to activate that row (and refresh it) instead
     * of inserting a duplicate.
     */
    @Test
    fun saving_a_seeded_place_activates_it_without_increasing_the_saved_count() = runTest {
        val existingId = locations.add(results[0])
        val vm = viewModel()
        vm.onQueryChange("wollongong")
        advanceTimeBy(400)
        runCurrent()

        vm.save(vm.state.first().results.first()).join()

        val saved = locations.observeAll().first()
        assertEquals("the duplicate must not be inserted", 1, saved.size)
        assertEquals(listOf(existingId), saved.map { it.id })
        assertEquals(existingId, settings.activeLocationId.first())
        assertEquals("the existing row must be refreshed", existingId, refresher.lastRefreshedId)
    }

    @Test
    fun a_failed_initial_fetch_does_not_complete_the_save() = runTest {
        refresher.result = false
        val vm = viewModel()
        vm.save(results[0]).join()
        runCurrent()
        assertFalse(vm.state.first().saved)
        assertTrue("save failed: ${vm.state.value}", vm.state.first().saveFailed)
        assertFalse(vm.state.first().saving)
        assertEquals(results[0].name, locations.get(requireNotNull(settings.activeLocationId.first()))!!.name)
    }

    @Test
    fun a_save_while_busy_waits_then_completes_its_targeted_fetch() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val state = RefreshState(object : com.crowleysimon.weather.work.ForecastRefresher {
            override suspend fun refreshAll() = com.crowleysimon.weather.work.RefreshResult.SUCCESS
            override suspend fun refreshOne(locationId: String): com.crowleysimon.weather.work.RefreshResult {
                calls += locationId
                if (calls.size == 1) gate.await()
                return if (calls.size == 1) {
                    com.crowleysimon.weather.work.RefreshResult.SUCCESS
                } else {
                    com.crowleysimon.weather.work.RefreshResult.TRANSIENT_FAILURE
                }
            }
        })
        val vm = viewModel(state)
        val first = vm.save(results[0])
        runCurrent()
        val second = vm.save(results[1])
        runCurrent()
        assertTrue(vm.state.first().saving)
        assertFalse(vm.state.first().saved)
        gate.complete(Unit)
        first.join(); second.join()
        runCurrent()
        assertEquals(2, calls.size)
        assertFalse("queued save state: ${vm.state.value}", vm.state.first().saved)
        assertTrue(vm.state.first().saveFailed)
        assertFalse(vm.state.first().saving)
        assertFalse(second.isCancelled)
    }

    @Test
    fun location_count_is_exposed_for_the_cap() = runTest {
        repeat(9) { i ->
            locations.add(GeoResult("Place $i", null, -34.0, 150.0, "Australia/Sydney"))
        }
        val vm = viewModel()
        runCurrent()
        assertEquals(9, vm.state.first().locationCount)
    }
}
