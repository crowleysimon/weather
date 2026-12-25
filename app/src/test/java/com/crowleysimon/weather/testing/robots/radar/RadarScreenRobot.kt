package com.crowleysimon.weather.testing.robots.radar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.crowleysimon.weather.data.RadarRules
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.ui.screens.radar.RadarScreen
import com.crowleysimon.weather.ui.screens.radar.RadarStatus
import com.crowleysimon.weather.ui.screens.radar.RadarUiState
import com.crowleysimon.weather.ui.screens.radar.RadarViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue

class RadarScreenRobot(
    harness: ScreenTestHarness,
) : WeatherScreenRobot(harness) {
    private lateinit var viewModel: RadarViewModel

    fun show(viewModel: RadarViewModel) {
        this.viewModel = viewModel
        driver.setContent {
            WeatherTheme {
                ScreenHost {
                    RadarScreen(onClose = {}, viewModel = viewModel)
                }
            }
        }
    }

    fun awaitReady(frameCount: Int? = null) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            viewModel.state.value.status == RadarStatus.READY &&
                (frameCount == null || viewModel.state.value.frames.size == frameCount)
        }
    }

    fun awaitZoomStep(step: Int) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) { viewModel.state.value.zoomStep == step }
    }

    fun assertReadyContent() {
        assertEventually("© OpenStreetMap · Radar © BoM via RainViewer")
        assertEventually("Pause")
        assertEventually("Frames")
        assertEventually("Wollongong")
        // Frame100s epoch in Australia/Sydney (UTC+10): 1970-01-01 10:01:40 → "10:01 am".
        // Pins that the header subtitle carries the *frame's* time, not just the name.
        assertEventually("Wollongong · 10:01 am")
        withCompose { assertHintBarPinned("Zoom") }
    }

    /** Preserves the 200 dp attribution cap and the canvas's measured height. */
    fun assertAttributionAndCanvasLayout() {
        assertEventually("© OpenStreetMap · Radar © BoM via RainViewer")
        waitForIdle()

        withCompose {
            val attribution = onNodeWithText(
                "© OpenStreetMap · Radar © BoM via RainViewer",
                substring = true,
            ).getUnclippedBoundsInRoot()
            // Two labelSmall lines are 2 × 14 dp ≈ 28 dp (32 dp with the 2 dp vertical
            // padding); three or more is 42 dp and up. The two-line cap must hold.
            assertTrue("the attribution grew to ${attribution.height}", attribution.height < 40.dp)
            // The old footer also credited Open-Meteo — a source this screen does not
            // show (About carries it) — so no rendered node may mention it. This holds
            // whatever width or font the environment wraps the credits at.
            assertTrue(
                "the footer still credits Open-Meteo",
                onAllNodes(hasText("Open-Meteo", substring = true))
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )

            // The map itself, as drawn: the fake OSM tiles are solid green and the
            // canvas clips to its bounds, so the green run down the centre column is
            // the canvas's height. The centre clears the bottom-left frame-position pill.
            val root = onRoot().getUnclippedBoundsInRoot()
            val pixels = onRoot().captureToImage().toPixelMap()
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
    }

    fun pausePlayback() = driver.pressRoot(Key.DirectionCenter)

    fun nextFrame() = driver.pressRoot(Key.DirectionRight)

    fun previousFrame() = driver.pressRoot(Key.DirectionLeft)

    fun zoomIn() = driver.pressRoot(Key.DirectionUp)

    fun zoomOut() = driver.pressRoot(Key.DirectionDown)

    fun assertBasemapDrawn() {
        withCompose {
            val pixels = onRoot().captureToImage().toPixelMap()
            val basemapSeen = (0 until pixels.width step 8).any { x ->
                (0 until pixels.height step 8).any { y -> pixels[x, y] == Color(0xFF00FF00) }
            }

            assertTrue("no basemap pixel found: the map never drew", basemapSeen)
        }
    }

    /**
     * Checks the marker's own semantics bounds before and after zooming, just as the
     * original assertions did: its centre differs from the fake basemap, the map stays
     * visible beside it, and its centre pixel is stable through both zoom directions.
     */
    fun assertCentreMarkerStaysCentredThroughZoom() {
        val marker = withCompose { onNodeWithContentDescription("Radar centred on Wollongong") }
        marker.assertExists()

        val initialCentre = assertCentreMarker(marker)
        zoomIn()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP + 1)
        assertEquals(
            "the marker must stay on the canvas centre when zooming in",
            initialCentre,
            assertCentreMarker(marker),
        )

        zoomOut()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP)
        assertEquals(
            "the marker must stay on the canvas centre when zooming out",
            initialCentre,
            assertCentreMarker(marker),
        )
    }

    fun assertZoomControls() {
        assertEventually("Zoom")

        zoomIn()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP + 1)

        zoomOut()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP)

        zoomOut()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP - 1)
    }

    fun assertZoomedStreetLevelBasemapCoverage() {
        zoomIn()
        awaitZoomStep(RadarRules.DEFAULT_ZOOM_STEP + 1)

        withCompose {
            // At the rung above the default the z9 basemap (solid green fake) must cover
            // the middle of the canvas entirely — no gaps from a mis-scaled or
            // mis-anchored layer.
            val rootBounds = onRoot().getUnclippedBoundsInRoot()
            val markerBounds = onNodeWithContentDescription("Radar centred on Wollongong")
                .getUnclippedBoundsInRoot()
            val pixels = onRoot().captureToImage().toPixelMap()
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
    }

    fun assertLoading() = assertEventually("Loading radar…")

    fun assertLoopPosition(position: String, header: String) {
        withCompose {
            onNodeWithText(position, substring = true).assertExists()
            onNodeWithText(header, substring = true).assertExists()
        }
    }

    fun assertTileGridCoversCanvas(state: RadarUiState, label: String = "the basemap") {
        val zoomStep = state.zoomStep
        val z = RadarRules.basemapZoom(zoomStep)
        val (fx, _) = RadarRules.fractionalTile(state.latitude!!, state.longitude!!, z)
        val tilePx = RadarRules.drawnTilePx(zoomStep, z).toFloat()
        val canvasHalfWidth = withCompose { onRoot().captureToImage().width / 2f }

        // The drawn extents relative to the canvas centre, in px. Left is negative
        // because it reaches to the left of the centre.
        val left = (state.osmTiles.keys.minOf { it.x } - fx) * tilePx
        val right = (state.osmTiles.keys.maxOf { it.x } + 1 - fx) * tilePx
        assertTrue(
            "$label covers [-${-left}, $right]px of a canvas that needs " +
                "±${canvasHalfWidth}px",
            -left >= canvasHalfWidth && right >= canvasHalfWidth,
        )
    }

    fun assertTilesNeverPaintOutsideCanvas() {
        withCompose {
            // The title sits in the header, above the radar canvas. The grid's edge
            // tiles extend past the canvas bounds, and Compose does not clip a Canvas
            // by default, so without an explicit clip the basemap paints over the
            // header — measured on the Qin F22Pro 2026-10-03.
            val title = onNodeWithText("Radar").getUnclippedBoundsInRoot()
            val root = onRoot().getUnclippedBoundsInRoot()
            val pixels = onRoot().captureToImage().toPixelMap()
            val density = pixels.height / (root.bottom - root.top).value
            val y = (((title.top + title.bottom).value / 2f) * density).toInt()
                .coerceIn(0, pixels.height - 1)

            val green = (0 until pixels.width).any { x -> pixels[x, y] == Color(0xFF00FF00) }
            assertFalse("basemap pixels painted over the header title row", green)
        }
    }

    fun awaitLoadingChip() {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) { loadingChips().isNotEmpty() }
    }

    fun awaitLoadingChipGone() {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) { loadingChips().isEmpty() }
    }

    fun assertMetadataError() {
        assertEventually("Radar unavailable")
        withCompose { assertHintBarPinned("Retry") }
    }

    fun assertRetryAvailable() {
        assertEventually("Radar unavailable")
        assertEventually("Retry")
    }

    fun retry() = driver.pressRoot(Key.DirectionCenter)

    fun assertRecovered() = assertEventually("Pause")

    private fun assertCentreMarker(marker: SemanticsNodeInteraction): Color {
        waitForIdle()
        return withCompose {
            val rootBounds = onRoot().getUnclippedBoundsInRoot()
            val markerBounds = marker.getUnclippedBoundsInRoot()
            val pixels = onRoot().captureToImage().toPixelMap()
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
            centrePixel
        }
    }

    private fun loadingChips() = withCompose {
        onAllNodesWithContentDescription("Loading radar…").fetchSemanticsNodes()
    }

    private fun assertEventually(text: String) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            withCompose {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        withCompose { onAllNodes(hasText(text, substring = true))[0].assertExists() }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
