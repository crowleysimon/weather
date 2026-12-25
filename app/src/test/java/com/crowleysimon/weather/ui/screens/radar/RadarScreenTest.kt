package com.crowleysimon.weather.ui.screens.radar

import android.content.Context
import android.util.Base64
import androidx.lifecycle.viewModelScope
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
import com.crowleysimon.weather.testing.robots.radar.RadarScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.testSettingsStore
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RadarScreenTest {
    @get:Rule
    val compose = ScreenTestHarness()

    private val screen = RadarScreenRobot(compose)

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore
    private lateinit var viewModel: RadarViewModel

    /** Opaque green stand-in for an OpenStreetMap basemap tile. */
    private val basemapPng: ByteArray = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNg+M/wHwAEAQH/cetH5QAAAABJRU5ErkJggg==",
        Base64.DEFAULT,
    )

    /** Fully transparent stand-in for a RainViewer radar tile (clear where it does not rain). */
    private val clearPng: ByteArray = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGBgAAAABQABpfZFQAAAAABJRU5ErkJggg==",
        Base64.DEFAULT,
    )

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
            val id = locations.add(
                GeoResult("Wollongong", "New South Wales", -34.42, 150.89, "Australia/Sydney"),
            )
            settings.setActiveLocationId(id)
        }
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        scope.cancel()
        database.close()
    }

    private fun tiles() = object : TileSource {
        override suspend fun fetch(url: String): ByteArray =
            if (url.contains("openstreetmap.org")) basemapPng else clearPng

        override suspend fun clearCache() = Unit
    }

    private fun setContent(
        source: RadarSource = readySource(),
        tileSource: TileSource = tiles(),
    ) {
        viewModel = RadarViewModel(locations, settings, source, tileSource, Dispatchers.Unconfined)
        screen.show(viewModel)
    }

    private fun readySource() = RadarSource {
        RadarMaps(
            host = "https://tilecache.rainviewer.com",
            pastFrames = listOf(
                RadarFrame(100L, "/v2/radar/1"),
                RadarFrame(700L, "/v2/radar/7"),
                RadarFrame(1300L, "/v2/radar/13"),
            ),
        )
    }

    @Test
    fun ready_state_shows_attribution_and_pause_affordance() {
        setContent(readySource())

        screen.assertReadyContent()
    }

    /**
     * The binding 200 dp width (the F25, where HintBar stacks its hints one per
     * row below 240 dp). The old footer credited Open-Meteo — a source this screen
     * does not show; the radar renders OpenStreetMap and RainViewer/BoM imagery —
     * and wraps to three lines here, stealing map height. With the tail gone and
     * the row capped at two lines, the map keeps its share.
     */
    @Test
    @Config(qualifiers = "w200dp-h400dp")
    fun attribution_is_capped_at_two_lines_and_the_canvas_keeps_its_height() {
        setContent(readySource())

        screen.assertAttributionAndCanvasLayout()
    }

    @Test
    fun ok_pauses_and_arrows_step_frames() {
        setContent(readySource())
        screen.awaitReady()

        screen.pausePlayback()
        assertFalse(viewModel.state.value.playing)

        val before = viewModel.state.value.frameIndex
        screen.nextFrame()
        assertEquals((before + 1) % 3, viewModel.state.value.frameIndex)
        screen.previousFrame()
        assertEquals(before, viewModel.state.value.frameIndex)
    }

    @Test
    fun basemap_is_drawn_beneath_the_transparent_radar_tiles() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertBasemapDrawn()
    }

    @Test
    fun centre_marker_names_the_location_and_stays_on_the_canvas_centre_through_zoom() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertCentreMarkerStaysCentredThroughZoom()
    }

    @Test
    fun up_and_down_zoom_and_the_hint_bar_offers_it() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertZoomControls()
    }

    @Test
    fun zoomed_in_step_draws_the_street_level_basemap_across_the_viewport() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertZoomedStreetLevelBasemapCoverage()
    }

    /**
     * The bottom-left pill is the loop's position, not a second copy of the
     * header time: with ten known frames it reads "<time> · n/10", and a step
     * moves it while the header follows the same frame.
     */
    @Test
    @Config(qualifiers = "w200dp-h400dp-mdpi")
    fun the_map_pill_shows_the_loop_position_and_moves_with_frame_steps() {
        val times = (0 until 10).map { 100L + it * 600L }
        val gate = CompletableDeferred<Unit>()
        setContent(
            RadarSource {
                gate.await()
                RadarMaps(
                    host = "https://tilecache.rainviewer.com",
                    pastFrames = times.mapIndexed { index, time ->
                        RadarFrame(time, "/v2/radar/$index")
                    },
                )
            },
        )
        // Hold the metadata until the canvas has reported its size, so the
        // budget keeps all ten frames rather than sizing from the fallback.
        screen.assertLoading()
        screen.waitForIdle()
        gate.complete(Unit)

        screen.awaitReady(frameCount = 10)

        // Pause before stepping so the position under test is stable.
        screen.pausePlayback()
        screen.waitForIdle()
        val stepsToFourth = (3 - viewModel.state.value.frameIndex + 10) % 10
        repeat(stepsToFourth) {
            screen.nextFrame()
        }
        screen.waitForIdle()

        assertEquals(3, viewModel.state.value.frameIndex)
        screen.assertLoopPosition("4/10", "Wollongong · 10:31 am")

        screen.nextFrame()
        screen.waitForIdle()

        assertEquals(4, viewModel.state.value.frameIndex)
        screen.assertLoopPosition("5/10", "Wollongong · 10:41 am")
    }

    @Test
    @Config(qualifiers = "w1100dp-h900dp")
    fun the_tile_grid_covers_the_whole_canvas_not_the_target_screen() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertTileGridCoversCanvas(viewModel.state.value)
    }

    /**
     * The opening load on a canvas wider than the 480×640 fallback (the F25's
     * 640 px): the grid must be chosen from the measured canvas, once.
     *
     * The location matters: the fallback grid's coverage of a 640 px canvas depends
     * on the fractional tile the location lands on. Canberra's leaves both edges
     * ~58–70 px short of the ±320 px needed, which is the defect the F25 walk hit;
     * Wollongong's fraction happens to cover, which is why the fallback-sized
     * suites never saw it. The metadata fetch is held open until the canvas area
     * has laid out — the ordering production gives — so the first grid choice is
     * deterministic.
     */
    @Test
    @Config(qualifiers = "w640dp-h680dp-mdpi")
    fun the_opening_load_targets_the_measured_canvas_once() {
        runBlocking {
            val id = locations.add(
                GeoResult(
                    "Canberra",
                    "Australian Capital Territory",
                    -35.28,
                    149.13,
                    "Australia/Sydney",
                ),
            )
            settings.setActiveLocationId(id)
        }

        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val source = RadarSource {
            calls.incrementAndGet()
            gate.await()
            readySource().weatherMaps()
        }
        setContent(source)

        // The first fetch is in flight while the screen lays out: the canvas is
        // measured before the fetch is released, so the grid can target it.
        screen.assertLoading()
        screen.waitForIdle()
        gate.complete(Unit)

        screen.awaitReady()
        // Pump the READY layout too: without the fix the canvas's size report lands
        // here and starts the second load.
        screen.waitForIdle()

        assertEquals("the opening load must not be repeated", 1, calls.get())

        // A single grid, and one that covers the canvas the screen actually has.
        screen.assertTileGridCoversCanvas(viewModel.state.value, label = "the opening basemap")
    }

    @Test
    fun tiles_never_paint_outside_the_canvas() {
        setContent(readySource())
        screen.awaitReady()

        screen.assertTilesNeverPaintOutsideCanvas()
    }

    @Test
    fun zooming_shows_a_loading_chip_until_the_new_tiles_land() {
        val gate = CompletableDeferred<Unit>()
        setContent(
            tileSource = object : TileSource {
                override suspend fun fetch(url: String): ByteArray? {
                    // Block the next rung's basemap. The radar URLs are the same at the
                    // default rung and the one above it (both z7@512, the cap), so only
                    // the basemap can hold this step in flight.
                    if (url.contains("openstreetmap.org/9/")) {
                        gate.await()
                    }
                    return if (url.contains("openstreetmap.org")) basemapPng else clearPng
                }

                override suspend fun clearCache() = Unit
            },
        )
        screen.awaitReady()

        screen.zoomIn()

        screen.awaitLoadingChip()
        assertEquals(
            "step must wait for the fetch",
            RadarRules.DEFAULT_ZOOM_STEP,
            viewModel.state.value.zoomStep,
        )

        gate.complete(Unit)

        screen.awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP + 1)
        screen.awaitLoadingChipGone()
    }

    @Test
    fun metadata_failure_shows_the_error_state() {
        setContent(RadarSource { throw IOException("down") })

        screen.assertMetadataError()
    }

    @Test
    fun ok_from_the_error_state_retries_and_recovers() {
        var attempts = 0
        setContent(
            RadarSource {
                if (attempts++ == 0) throw IOException("down") else readySource().weatherMaps()
            },
        )
        screen.assertRetryAvailable()

        screen.retry()

        screen.assertRecovered()
    }
}
