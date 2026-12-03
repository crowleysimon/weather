package com.crowleysimon.weather.ui.screens.radar

import android.content.Context
import android.util.Base64
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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
    val composeRule = createComposeRule()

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
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    RadarScreen(onClose = { }, viewModel = viewModel)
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

        assertEventually("© OpenStreetMap · Radar © BoM via RainViewer")
        assertEventually("Pause")
        assertEventually("Frames")
        assertEventually("Wollongong")
        // Frame100s epoch in Australia/Sydney (UTC+10): 1970-01-01 10:01:40 → "10:01 am".
        // Pins that the header subtitle carries the *frame's* time, not just the name.
        assertEventually("Wollongong · 10:01 am")
        composeRule.assertHintBarPinned("Zoom")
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

        assertEventually("© OpenStreetMap · Radar © BoM via RainViewer")
        composeRule.waitForIdle()

        val attribution = composeRule
            .onNodeWithText("© OpenStreetMap · Radar © BoM via RainViewer", substring = true)
            .getUnclippedBoundsInRoot()
        // Two labelSmall lines are 2 × 14 dp ≈ 28 dp (32 dp with the 2 dp vertical
        // padding); three or more is 42 dp and up. The two-line cap must hold.
        assertTrue("the attribution grew to ${attribution.height}", attribution.height < 40.dp)
        // The old footer also credited Open-Meteo — a source this screen does not
        // show (About carries it) — so no rendered node may mention it. This holds
        // whatever width or font the environment wraps the credits at.
        assertTrue(
            "the footer still credits Open-Meteo",
            composeRule.onAllNodes(hasText("Open-Meteo", substring = true))
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // The map itself, as drawn: the fake OSM tiles are solid green and the
        // canvas clips to its bounds, so the green run down the centre column is
        // the canvas's height. The centre clears the bottom-left frame-position pill.
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val density = pixels.height / (root.bottom - root.top).value
        val centre = pixels.width / 2
        val greenRows = (0 until pixels.height).filter { y ->
            pixels[centre, y] == Color(0xFF00FF00)
        }
        assertTrue("the basemap never drew", greenRows.isNotEmpty())
        val mapHeight = (greenRows.last() - greenRows.first() + 1).dp / density
        assertTrue(
            "the map shrank to $mapHeight on the 200 dp screen",
            mapHeight >= 200.dp,
        )
    }

    @Test
    fun ok_pauses_and_arrows_step_frames() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.status == RadarStatus.READY }

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertFalse(viewModel.state.value.playing)

        val before = viewModel.state.value.frameIndex
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals((before + 1) % 3, viewModel.state.value.frameIndex)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(before, viewModel.state.value.frameIndex)
    }

    @Test
    fun basemap_is_drawn_beneath_the_transparent_radar_tiles() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }

        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val basemapSeen = (0 until pixels.width step 8).any { x ->
            (0 until pixels.height step 8).any { y -> pixels[x, y] == Color(0xFF00FF00) }
        }

        assertTrue("no basemap pixel found: the map never drew", basemapSeen)
    }

    @Test
    fun centre_marker_names_the_location_and_stays_on_the_canvas_centre_through_zoom() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }

        val marker = composeRule.onNodeWithContentDescription("Radar centred on Wollongong")
        marker.assertExists()

        val initialCentre = assertCentreMarker(marker)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1
        }
        assertEquals(
            "the marker must stay on the canvas centre when zooming in",
            initialCentre,
            assertCentreMarker(marker),
        )

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP
        }
        assertEquals(
            "the marker must stay on the canvas centre when zooming out",
            initialCentre,
            assertCentreMarker(marker),
        )
    }

    /**
     * Checks the marker's own semantics bounds: the pixel at that centre must
     * differ from the fake basemap, and the map must still be visible beside it.
     * Returns the centre pixel so the caller can pin the marker through zooms.
     */
    private fun assertCentreMarker(marker: SemanticsNodeInteraction): Color {
        composeRule.waitForIdle()
        val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
        val markerBounds = marker.getUnclippedBoundsInRoot()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val density = pixels.height / (rootBounds.bottom - rootBounds.top).value
        val centreX = (((markerBounds.left + markerBounds.right).value / 2f) * density)
            .roundToInt()
            .coerceIn(0, pixels.width - 1)
        val centreY = (((markerBounds.top + markerBounds.bottom).value / 2f) * density)
            .roundToInt()
            .coerceIn(0, pixels.height - 1)
        val surroundingX = (centreX + 80).coerceAtMost(pixels.width - 1)

        assertEquals(
            "the surrounding map is not the fake basemap",
            Color(0xFF00FF00),
            pixels[surroundingX, centreY],
        )
        val centrePixel = pixels[centreX, centreY]
        assertNotEquals(
            "the map centre has no marker",
            Color(0xFF00FF00),
            centrePixel,
        )
        return centrePixel
    }

    @Test
    fun up_and_down_zoom_and_the_hint_bar_offers_it() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }
        assertEventually("Zoom")

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP - 1
        }
    }

    @Test
    fun zoomed_in_step_draws_the_street_level_basemap_across_the_viewport() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1
        }

        // At the rung above the default the z9 basemap (solid green fake) must cover
        // the middle of the canvas entirely — no gaps from a mis-scaled or
        // mis-anchored layer.
        val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
        val markerBounds = composeRule
            .onNodeWithContentDescription("Radar centred on Wollongong")
            .getUnclippedBoundsInRoot()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val density = pixels.height / (rootBounds.bottom - rootBounds.top).value
        val cx = (((markerBounds.left + markerBounds.right).value / 2f) * density)
            .roundToInt()
            .coerceIn(0, pixels.width - 1)
        val cy = (((markerBounds.top + markerBounds.bottom).value / 2f) * density)
            .roundToInt()
            .coerceIn(0, pixels.height - 1)
        var gaps = 0
        for (dx in -96..96 step 16) {
            for (dy in -96..96 step 16) {
                // The centre marker is deliberately not basemap; exclude its halo.
                if (dx * dx + dy * dy <= 48 * 48) continue
                if (pixels[cx + dx, cy + dy] != Color(0xFF00FF00)) gaps++
            }
        }
        assertEquals("uncovered pixels in the central viewport", 0, gaps)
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
        assertEventually("Loading radar…")
        composeRule.waitForIdle()
        gate.complete(Unit)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY &&
                viewModel.state.value.frames.size == 10
        }

        // Pause before stepping so the position under test is stable.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        val stepsToFourth = (3 - viewModel.state.value.frameIndex + 10) % 10
        repeat(stepsToFourth) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        }
        composeRule.waitForIdle()

        assertEquals(3, viewModel.state.value.frameIndex)
        composeRule.onNodeWithText("4/10", substring = true).assertExists()
        composeRule.onNodeWithText("Wollongong · 10:31 am", substring = true).assertExists()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()

        assertEquals(4, viewModel.state.value.frameIndex)
        composeRule.onNodeWithText("5/10", substring = true).assertExists()
        composeRule.onNodeWithText("Wollongong · 10:41 am", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "w1100dp-h900dp")
    fun the_tile_grid_covers_the_whole_canvas_not_the_target_screen() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }
        val state = viewModel.state.value
        val zoomStep = state.zoomStep
        val z = RadarRules.basemapZoom(zoomStep)
        val (fx, _) = RadarRules.fractionalTile(state.latitude!!, state.longitude!!, z)
        val tilePx = RadarRules.drawnTilePx(zoomStep, z).toFloat()
        val canvasHalfWidth = composeRule.onRoot().captureToImage().width / 2f

        // The drawn extents relative to the canvas centre, in px. Left is negative
        // because it reaches to the left of the centre.
        val left = (state.osmTiles.keys.minOf { it.x } - fx) * tilePx
        val right = (state.osmTiles.keys.maxOf { it.x } + 1 - fx) * tilePx
        assertTrue(
            "the basemap covers [-${-left}, $right]px of a canvas that needs " +
                "±${canvasHalfWidth}px",
            -left >= canvasHalfWidth && right >= canvasHalfWidth,
        )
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
        assertEventually("Loading radar…")
        composeRule.waitForIdle()
        gate.complete(Unit)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }
        // Pump the READY layout too: without the fix the canvas's size report lands
        // here and starts the second load.
        composeRule.waitForIdle()

        assertEquals("the opening load must not be repeated", 1, calls.get())

        // A single grid, and one that covers the canvas the screen actually has.
        val state = viewModel.state.value
        val zoomStep = state.zoomStep
        val z = RadarRules.basemapZoom(zoomStep)
        val (fx, _) = RadarRules.fractionalTile(state.latitude!!, state.longitude!!, z)
        val tilePx = RadarRules.drawnTilePx(zoomStep, z).toFloat()
        val canvasHalfWidth = composeRule.onRoot().captureToImage().width / 2f
        val left = (state.osmTiles.keys.minOf { it.x } - fx) * tilePx
        val right = (state.osmTiles.keys.maxOf { it.x } + 1 - fx) * tilePx
        assertTrue(
            "the opening basemap covers [-${-left}, $right]px of a canvas that needs " +
                "±${canvasHalfWidth}px",
            -left >= canvasHalfWidth && right >= canvasHalfWidth,
        )
    }

    @Test
    fun tiles_never_paint_outside_the_canvas() {
        setContent(readySource())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }

        // The title sits in the header, above the radar canvas. The grid's edge
        // tiles extend past the canvas bounds, and Compose does not clip a Canvas
        // by default, so without an explicit clip the basemap paints over the
        // header — measured on the Qin F22Pro 2026-10-03.
        val title = composeRule.onNodeWithText("Radar").getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val density = pixels.height / (root.bottom - root.top).value
        val y = (((title.top + title.bottom).value / 2f) * density).toInt()
            .coerceIn(0, pixels.height - 1)

        val green = (0 until pixels.width).any { x -> pixels[x, y] == Color(0xFF00FF00) }
        assertFalse("basemap pixels painted over the header title row", green)
    }

    @Test
    fun zooming_shows_a_loading_chip_until_the_new_tiles_land() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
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
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.status == RadarStatus.READY
        }

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }

        composeRule.waitUntil(timeoutMillis = 5_000) { loadingChips().isNotEmpty() }
        assertEquals(
            "step must wait for the fetch",
            RadarRules.DEFAULT_ZOOM_STEP,
            viewModel.state.value.zoomStep,
        )

        gate.complete(Unit)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP + 1
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { loadingChips().isEmpty() }
    }

    private fun loadingChips() = composeRule
        .onAllNodesWithContentDescription("Loading radar…")
        .fetchSemanticsNodes()

    @Test
    fun metadata_failure_shows_the_error_state() {
        setContent(RadarSource { throw IOException("down") })

        assertEventually("Radar unavailable")
        composeRule.assertHintBarPinned("Retry")
    }

    @Test
    fun ok_from_the_error_state_retries_and_recovers() {
        var attempts = 0
        setContent(
            RadarSource {
                if (attempts++ == 0) throw IOException("down") else readySource().weatherMaps()
            },
        )
        assertEventually("Radar unavailable")
        assertEventually("Retry")

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEventually("Pause")
    }
}
