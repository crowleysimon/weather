package com.crowleysimon.weather.ui.screens.radar

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.RadarRules
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.RadarFrame
import com.crowleysimon.weather.network.RadarMaps
import com.crowleysimon.weather.network.RadarSource
import com.crowleysimon.weather.network.TileSource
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RadarRequestBudgetTest {
    @get:Rule val main = MainDispatcherRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var repo: LocationRepository
    private lateinit var settings: com.crowleysimon.weather.settings.SettingsStore
    private lateinit var tiles: CountingTiles

    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), WeatherDatabase::class.java,
        ).allowMainThreadQueries().setQueryExecutor { it.run() }.build()
        repo = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        settings = testSettingsStore(ApplicationProvider.getApplicationContext(), scope)
        tiles = CountingTiles()
    }
    @After fun tearDown() { scope.cancel(); database.close() }

    @Test fun an_unaffordable_single_grid_makes_no_tile_requests() = runTest {
        val vm = viewModel()
        // Measure the hostile viewport before activation, or the normal initial
        // load legitimately completes with the fallback size before this call.
        vm.onCanvasSize(100_000, 100_000)
        seed()
        withTimeout(2_000) { vm.state.first { it.status == RadarStatus.ERROR } }
        assertTrue("requests must not accumulate across zooms: ${tiles.fetched.size}",
            tiles.fetched.isEmpty())
    }

    @Test fun every_zoom_recomputes_requests_memory_and_prior_usage() = runTest {
        seed()
        val vm = viewModel()
        withTimeout(2_000) { vm.state.first { it.status == RadarStatus.READY && !it.tilesLoading } }
        val initialCalls = tiles.fetched.size.toLong()
        assertTrue(initialCalls in 2L..RadarRules.REQUEST_BUDGET.toLong())

        vm.zoom(-1)
        advanceUntilIdle()
        val afterFirst = tiles.fetched.size.toLong()
        assertTrue("a smaller grid can afford at least one zoom", afterFirst > initialCalls)
        assertTrue("each target grid gets its own bounded budget",
            afterFirst - initialCalls <= RadarRules.REQUEST_BUDGET)
        assertTrue(residentBytes(vm.state.value) <= RadarRules.MAX_RESIDENT_BITMAP_BYTES)

        vm.zoom(1)
        advanceUntilIdle()
        // A cancelled previous grid counts its admitted calls. Never allow that
        // bookkeeping to produce a negative allowance for this new target grid.
        assertTrue(tiles.fetched.size - afterFirst <= RadarRules.REQUEST_BUDGET)
        assertTrue(residentBytes(vm.state.value) <= RadarRules.MAX_RESIDENT_BITMAP_BYTES)
    }

    @Test fun a_single_oversize_radar_or_basemap_frame_has_zero_budget() {
        assertEquals(0, RadarRules.framesWithinBudget(13, RadarRules.MAX_TILES_PER_FRAME + 1, 0))
        assertEquals(0, RadarRules.framesWithinBudget(13, 1, RadarRules.MAX_TILES_PER_FRAME + 1))
    }

    private suspend fun seed() {
        val id = repo.add(GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"))
        settings.setActiveLocationId(id)
    }

    private fun viewModel() = RadarViewModel(
        repo, settings,
        RadarSource { RadarMaps("https://tilecache.rainviewer.com", List(13) { RadarFrame(it * 600L, "/frame/$it") }) },
        tiles, Dispatchers.Unconfined,
    )

    private fun residentBytes(state: RadarUiState): Long =
        (state.osmTiles.size * 128L * 128 * 4) +
            (state.frames.size * (state.frames.maxOfOrNull { it.tiles.size } ?: 0) *
                if (state.zoomStep > 0) RadarRules.MAX_DECODED_TILE_BYTES else 128L * 128 * 4)

    private class CountingTiles : TileSource {
        val fetched = mutableListOf<String>()
        val png = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==", Base64.DEFAULT,
        )
        override suspend fun fetch(url: String): ByteArray? { fetched += url; return png }
        override suspend fun clearCache() = Unit
    }
}
