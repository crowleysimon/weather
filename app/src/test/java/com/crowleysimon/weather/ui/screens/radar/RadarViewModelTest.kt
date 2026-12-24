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
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.testSettingsStore
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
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
class RadarViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore

    private val onePixelPng: ByteArray = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
        Base64.DEFAULT,
    )

    private class FakeTiles(
        private val bytes: ByteArray?,
    ) : TileSource {
        val fetched = mutableListOf<String>()
        override suspend fun fetch(url: String): ByteArray? {
            fetched += url
            return bytes
        }

        override suspend fun clearCache() = Unit
    }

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

    private suspend fun seedActiveLocation() = locations.add(
        GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
    ).also { settings.setActiveLocationId(it) }

    private fun maps(vararg times: Long) = RadarMaps(
        host = "https://tilecache.rainviewer.com",
        pastFrames = times.map { RadarFrame(timeSec = it, path = "/v2/radar/$it") },
    )

    private fun viewModel(
        source: RadarSource,
        tiles: TileSource,
    ) = RadarViewModel(locations, settings, source, tiles, Dispatchers.Unconfined)

    @Test
    fun ready_state_prefetches_all_frames_and_osm_tiles() = runTest {
        seedActiveLocation()
        val tiles = FakeTiles(onePixelPng)
        val vm = viewModel(RadarSource { maps(100L, 700L, 1300L) }, tiles)

        // The newest frame paints first; the loop is complete once every fetched
        // frame has landed and been prepended behind it.
        val state = vm.state.first { it.status == RadarStatus.READY && it.frames.size == 3 }

        assertEquals(3, state.frames.size)
        assertTrue("expected playing", state.playing)
        assertEquals(
            "the settled loop runs oldest → newest",
            listOf(100L, 700L, 1300L),
            state.frames.map { it.timeSec },
        )
        assertTrue(
            "frame tile counts: ${state.frames.map { it.tiles.size }}",
            state.frames.all { it.tiles.size in 1..12 },
        )
        assertTrue("osm tile count: ${state.osmTiles.size}", state.osmTiles.size in 1..12)
        assertTrue("fetched: ${tiles.fetched.take(3)}", tiles.fetched.any { it.contains("openstreetmap") })
        assertTrue(
            "radar urls: ${tiles.fetched.filter { it.contains("tilecache") }.take(2)}",
            tiles.fetched.any { it.contains("tilecache.rainviewer.com") },
        )
    }

    /**
     * The default rung is one step in from the ladder's middle: the basemap is fetched
     * at z8 and the rain as RainViewer's real 512 px tiles at the z7 cap, drawn 1:1.
     * Those two URLs are the rung's own signature — the z7/256 pair is what the old
     * default fetched, and asserting it here is what pins the opening view closer.
     */
    @Test
    fun the_opening_load_targets_the_default_rung() = runTest {
        seedActiveLocation()
        val tiles = FakeTiles(onePixelPng)
        val vm = viewModel(RadarSource { maps(100L, 700L) }, tiles)

        val state = vm.state.first { it.status == RadarStatus.READY }

        assertEquals(RadarRules.DEFAULT_ZOOM_STEP, state.zoomStep)
        assertTrue(
            "the opening basemap must be the z8 rung, fetched: " +
                "${tiles.fetched.filter { "openstreetmap" in it }.take(3)}",
            tiles.fetched.any { it.contains("openstreetmap.org/8/") },
        )
        assertTrue(
            "the opening rain must be 512 px tiles, fetched: " +
                "${tiles.fetched.filter { "tilecache" in it }.take(3)}",
            tiles.fetched.any { it.contains("/512/7/") },
        )
    }

    @Test
    fun request_budget_trims_the_frame_list_to_the_most_recent_frames() = runTest {
        val tiles = FakeTiles(onePixelPng)
        val twentyFive = (1L..25L).map { it * 600L }
        val vm = viewModel(RadarSource { maps(*twentyFive.toLongArray()) }, tiles)
        // Establish the viewport before activating the place; otherwise the
        // unconfined initial load completes against the 480 × 640 fallback.
        vm.onCanvasSize(16, 16)
        seedActiveLocation()

        vm.state.first { it.status == RadarStatus.READY && !it.tilesLoading }
        val expected = RadarRules.framesWithinBudget(
            availableFrames = 25,
            // A 16 px viewport at the default rung has one 512 px rain tile.
            tilesPerFrame = 1,
            osmTiles = 6,
        )
        // Native 512 px radar bitmaps cap the loop before the request ceiling.
        assertEquals(23, expected)
        assertEquals(expected, vm.state.value.frames.size)
        assertEquals(twentyFive.takeLast(expected), vm.state.value.frames.map { it.timeSec })
    }

    @Test
    fun stepping_wraps_and_pauses() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps(100L, 700L, 1300L) }, FakeTiles(onePixelPng))
        vm.state.first { it.status == RadarStatus.READY && it.frames.size == 3 }
        assertTrue(vm.state.value.playing)
        assertEquals("it opens on the newest frame", 2, vm.state.value.frameIndex)

        vm.step(1)
        assertEquals("Right at the newest frame wraps to the oldest", 0, vm.state.value.frameIndex)
        assertTrue(!vm.state.value.playing)

        vm.step(-1)
        assertEquals("Left at the oldest frame wraps to the newest", 2, vm.state.value.frameIndex)
    }

    @Test
    fun toggle_playing_flips_the_flag() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps(100L) }, FakeTiles(onePixelPng))
        vm.state.first { it.status == RadarStatus.READY }

        vm.togglePlaying()
        assertTrue(!vm.state.value.playing)
        vm.togglePlaying()
        assertTrue(vm.state.value.playing)
    }

    @Test
    fun empty_frame_list_is_no_frames() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps() }, FakeTiles(onePixelPng))

        val state = vm.state.first { it.status != RadarStatus.LOADING }

        assertEquals(RadarStatus.NO_FRAMES, state.status)
        assertTrue(state.frames.isEmpty())
    }

    @Test
    fun metadata_failure_is_error() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { throw IOException("down") }, FakeTiles(onePixelPng))

        val state = vm.state.first { it.status != RadarStatus.LOADING }

        assertEquals(RadarStatus.ERROR, state.status)
    }

    @Test
    fun all_tiles_failing_is_error() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps(100L) }, FakeTiles(null))

        val state = vm.state.first { it.status != RadarStatus.LOADING }

        assertEquals(RadarStatus.ERROR, state.status)
    }

    @Test
    fun short_frame_list_plays_what_exists() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps(100L, 700L) }, FakeTiles(onePixelPng))

        val state = vm.state.first { it.status == RadarStatus.READY && it.frames.size == 2 }

        assertEquals(2, state.frames.size)
        assertEquals("it opens on the newest frame", 1, vm.state.value.frameIndex)
        vm.step(1)
        assertEquals(0, vm.state.value.frameIndex) // wrapped, no division by zero
        vm.step(1)
        assertEquals(1, vm.state.value.frameIndex)
    }

    /**
     * The streaming load, at the unit level: the newest frame publishes READY and
     * starts the loop while the older frames are held; each older frame is then
     * prepended behind the shown frame without moving it. The settled index proves
     * the index tracked the prepends — an index left at 0 would show the oldest
     * frame after the load, and an appending fetch would settle in the wrong order.
     */
    @Test
    fun the_newest_frame_paints_first_and_older_frames_prepend_behind_it() = runTest {
        seedActiveLocation()
        val gate = CompletableDeferred<Unit>()
        val tiles = object : TileSource {
            override suspend fun fetch(url: String): ByteArray? {
                if (url.contains("/v2/radar/100/") || url.contains("/v2/radar/700/")) gate.await()
                return onePixelPng
            }

            override suspend fun clearCache() = Unit
        }
        val vm = viewModel(RadarSource { maps(100L, 700L, 1300L) }, tiles)

        val painting = vm.state.first { it.status == RadarStatus.READY }

        assertEquals(
            "only the newest frame is in the loop while the older fetches are held",
            listOf(1300L),
            painting.frames.map { it.timeSec },
        )
        assertEquals(0, painting.frameIndex)
        assertTrue(painting.playing)

        gate.complete(Unit)

        val settled = vm.state.first { it.frames.size == 3 }
        assertEquals(listOf(100L, 700L, 1300L), settled.frames.map { it.timeSec })
        assertEquals("the shown frame stays the newest as older frames prepend", 2, settled.frameIndex)
        assertTrue(settled.playing)
    }

    @Test
    fun zoom_moves_up_the_ladder_and_refetches_tiles_for_the_new_step() = runTest {
        seedActiveLocation()
        val tiles = FakeTiles(onePixelPng)
        val vm = viewModel(RadarSource { maps(100L, 700L, 1300L) }, tiles)
        val before = vm.state.first { it.status == RadarStatus.READY }

        vm.zoom(1)

        val zoomed = vm.state.first { it.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1 }
        // The basemap is the rung's own signature: the default rung already fetched
        // z8, so only z9 can prove this step went one rung further.
        assertTrue(
            "expected z9 basemap urls, got: ${tiles.fetched.filter { it.contains("openstreetmap") }.take(3)}",
            tiles.fetched.any { it.contains("openstreetmap.org/9/") },
        )
        assertTrue(
            "expected 512px radar urls, got: ${tiles.fetched.filter { it.contains("tilecache") }.take(3)}",
            tiles.fetched.any { it.contains("/512/7/") },
        )
        // The loop, play state, and status survive the refetch.
        assertEquals(before.frames.size, zoomed.frames.size)
        assertEquals(before.frameIndex, zoomed.frameIndex)
        assertTrue(zoomed.playing)
        assertEquals(RadarStatus.READY, zoomed.status)
    }

    @Test
    fun zoom_stops_at_both_ends_of_the_ladder() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { maps(100L) }, FakeTiles(onePixelPng))
        vm.state.first { it.status == RadarStatus.READY }

        repeat(9) { vm.zoom(1) }
        vm.state.first { it.zoomStep == RadarRules.ZOOM_STEP_MAX }
        vm.zoom(1)
        assertEquals(RadarRules.ZOOM_STEP_MAX, vm.state.value.zoomStep)

        repeat(9) { vm.zoom(-1) }
        vm.state.first { it.zoomStep == RadarRules.ZOOM_STEP_MIN }
        vm.zoom(-1)
        assertEquals(RadarRules.ZOOM_STEP_MIN, vm.state.value.zoomStep)
    }

    @Test
    fun a_step_whose_radar_tiles_fail_keeps_the_current_view() = runTest {
        seedActiveLocation()
        // The default rung itself fetches z8 and 512 px tiles, so the failure is armed
        // only once the opening load has landed — otherwise it would take the very
        // first paint down instead of the step under test.
        val armed = java.util.concurrent.atomic.AtomicBoolean(false)
        val nextRungBasemap = "openstreetmap.org/${RadarRules.basemapZoom(RadarRules.DEFAULT_ZOOM_STEP + 1)}/"
        val tiles = object : TileSource {
            override suspend fun fetch(url: String): ByteArray? =
                if (armed.get() && (url.contains("/512/") || url.contains(nextRungBasemap))) null
                else onePixelPng

            override suspend fun clearCache() = Unit
        }
        val vm = viewModel(RadarSource { maps(100L, 700L) }, tiles)
        val before = vm.state.first { it.status == RadarStatus.READY }
        armed.set(true)

        vm.zoom(1)
        advanceUntilIdle()

        val after = vm.state.value
        assertEquals(RadarRules.DEFAULT_ZOOM_STEP, after.zoomStep)
        assertEquals(RadarStatus.READY, after.status)
        assertFalse("no stuck loading chip", after.tilesLoading)
        assertTrue("the visible frame must survive a failed zoom", after.currentFrame === before.currentFrame)
    }

    @Test
    fun zoom_is_ignored_unless_the_radar_is_ready() = runTest {
        seedActiveLocation()
        val vm = viewModel(RadarSource { throw IOException("down") }, FakeTiles(onePixelPng))
        vm.state.first { it.status == RadarStatus.ERROR }

        vm.zoom(1)
        advanceUntilIdle()

        assertEquals(RadarRules.DEFAULT_ZOOM_STEP, vm.state.value.zoomStep)
        assertEquals(RadarStatus.ERROR, vm.state.value.status)
    }

    @Test
    fun zoom_preserves_the_paused_frame_timestamp_in_both_directions() = runTest {
        // Zoom in.
        seedActiveLocation()
        val tilesIn = FakeTiles(onePixelPng)
        val vmIn = viewModel(RadarSource { maps(100L, 700L, 1300L) }, tilesIn)
        vmIn.state.first { it.status == RadarStatus.READY && it.frames.size == 3 }
        vmIn.step(-1) // pause on the middle frame (700L)
        assertEquals(1, vmIn.state.value.frameIndex)
        assertFalse(vmIn.state.value.playing)
        assertEquals(700L, vmIn.state.value.currentFrame?.timeSec)

        vmIn.zoom(1)
        val zoomedIn = vmIn.state.first {
            it.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1 && it.frames.size == 3
        }
        assertEquals(
            "zoom in should keep the paused frame's timestamp",
            700L,
            zoomedIn.currentFrame?.timeSec,
        )

        // Zoom out.
        val tilesOut = FakeTiles(onePixelPng)
        val vmOut = viewModel(RadarSource { maps(100L, 700L, 1300L) }, tilesOut)
        vmOut.state.first { it.status == RadarStatus.READY && it.frames.size == 3 }
        vmOut.step(-1) // pause on the middle frame (700L)
        assertEquals(1, vmOut.state.value.frameIndex)
        assertFalse(vmOut.state.value.playing)

        vmOut.zoom(-1)
        val zoomedOut = vmOut.state.first {
            it.zoomStep == RadarRules.DEFAULT_ZOOM_STEP - 1 && it.frames.size == 3
        }
        assertEquals(
            "zoom out should keep the paused frame's timestamp",
            700L,
            zoomedOut.currentFrame?.timeSec,
        )
    }
}
