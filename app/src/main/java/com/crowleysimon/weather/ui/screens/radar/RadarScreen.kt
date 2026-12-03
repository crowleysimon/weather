package com.crowleysimon.weather.ui.screens.radar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.weather.R
import com.crowleysimon.weather.data.RadarRules
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.weather.ui.format.Formatters
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun RadarScreen(
    onClose: () -> Unit,
    onAddLocation: () -> Unit = onClose,
    viewModel: RadarViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val screenFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    LaunchedEffect(state.playing, state.status) {
        while (state.playing && state.status == RadarStatus.READY) {
            delay(RadarViewModel.FRAME_INTERVAL_MS)
            viewModel.advance()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(screenFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> {
                        // Toggling the loop is an action, so a held OK must not start
                        // and stop it at repeat rate. DirectionLeft and Right below
                        // step frames and are left open on purpose.
                        if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                            return@onPreviewKeyEvent true
                        }
                        when (state.status) {
                            RadarStatus.READY -> viewModel.togglePlaying()
                            RadarStatus.NO_LOCATION -> onAddLocation()
                            // Retry only when the fetch has actually failed or has
                            // nothing to show: during LOADING it is already in
                            // flight, and restarting would cancel the wait and
                            // re-request the metadata and every tile.
                            RadarStatus.ERROR, RadarStatus.NO_FRAMES -> viewModel.retry()
                            RadarStatus.LOADING -> Unit
                        }
                        true
                    }

                    Key.DirectionLeft -> {
                        viewModel.step(-1)
                        true
                    }

                    Key.DirectionRight -> {
                        viewModel.step(1)
                        true
                    }

                    Key.DirectionUp -> {
                        viewModel.zoom(1)
                        true
                    }

                    Key.DirectionDown -> {
                        viewModel.zoom(-1)
                        true
                    }

                    else -> false
                }
            },
    ) {
        ScreenHeader(
            title = stringResource(R.string.title_radar),
            subtitle = radarSubtitle(state),
        )

        // The radar viewport, composed in every state. The opening load runs before
        // the canvas exists, so the size must be reported from a box that is always
        // here: listening on the canvas alone leaves the first grid on the
        // 480×640 fallback, and on a wider screen READY then re-measures and the
        // whole fetch repeats. Reporting here means the first load targets the
        // measured canvas exactly once.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { viewModel.onCanvasSize(it.width, it.height) },
        ) {
            when (state.status) {
                RadarStatus.LOADING -> EmptyState(
                    title = stringResource(R.string.radar_loading),
                    modifier = Modifier.fillMaxSize(),
                )

                RadarStatus.NO_FRAMES -> EmptyState(
                    title = stringResource(R.string.radar_empty),
                    modifier = Modifier.fillMaxSize(),
                )

                RadarStatus.NO_LOCATION -> EmptyState(
                    title = stringResource(R.string.radar_no_location),
                    modifier = Modifier.fillMaxSize(),
                )

                RadarStatus.ERROR -> EmptyState(
                    title = stringResource(R.string.radar_error),
                    modifier = Modifier.fillMaxSize(),
                )

                RadarStatus.READY -> {
                    val framePosition = framePositionText(state)
                    val loadingLabel = stringResource(R.string.radar_loading)
                    RadarCanvas(
                        state = state,
                        modifier = Modifier
                            .fillMaxSize()
                            // Compose does not clip a Canvas: without this the
                            // grid's edge tiles paint over the header (and behind
                            // the hint bar) once the markers line up off the
                            // canvas bounds.
                            .clipToBounds(),
                    )
                    if (framePosition != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                        ) {
                            Text(
                                text = framePosition,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (state.tilesLoading) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .semantics { contentDescription = loadingLabel },
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp).padding(3.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.status == RadarStatus.READY) {
            Text(
                text = stringResource(R.string.radar_attribution),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // The credits must not take map height on the narrowest screens:
                // two lines are the cap, whatever the width.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }

        val stateHints: List<Hint> = when (state.status) {
            RadarStatus.READY -> listOf(
                Hint(
                    stringResource(R.string.key_ok),
                    stringResource(
                        if (state.playing) R.string.hint_pause else R.string.hint_play,
                    ),
                    { viewModel.togglePlaying() },
                ),
                Hint("◀▶", stringResource(R.string.hint_frames), { viewModel.step(1) }),
                Hint("▲▼", stringResource(R.string.hint_zoom), { viewModel.zoom(1) }),
            )

            RadarStatus.NO_LOCATION -> listOf(
                Hint(
                    stringResource(R.string.key_ok),
                    stringResource(R.string.action_add_location),
                    onAddLocation,
                ),
            )

            // A real fetch failure still has something to retry. During LOADING
            // the fetch is already in flight, so OK has nothing to do; and with
            // no location or no frame loop the frame and zoom keys are inert.
            RadarStatus.ERROR, RadarStatus.NO_FRAMES -> listOf(
                Hint(
                    stringResource(R.string.key_ok),
                    stringResource(R.string.hint_retry),
                    { viewModel.retry() },
                ),
            )

            RadarStatus.LOADING -> emptyList()
        }
        HintBar(hints = stateHints)
    }
}

/** "Wollongong · 2:10 pm" — the frame's local time via the location's timezone. */
@Composable
private fun radarSubtitle(state: RadarUiState): String? {
    val name = state.locationName ?: return null
    return frameTimeText(state)?.let { "$name · $it" } ?: name
}

/** "7:00 pm" — the current frame's local time in the location's timezone. */
private fun frameTimeText(state: RadarUiState): String? {
    val zone = state.timezone?.let(ZoneId::of) ?: return null
    val timeSec = state.currentFrame?.timeSec ?: return null
    return Formatters.frameTime(timeSec, zone)
}

/** "7:00 pm · 4/10" — that time plus the frame's one-based position in the loop. */
private fun framePositionText(state: RadarUiState): String? {
    val time = frameTimeText(state) ?: return null
    return "$time · ${state.frameIndex + 1}/${state.frames.size}"
}

@Composable
private fun RadarCanvas(state: RadarUiState, modifier: Modifier) {
    val frame = state.currentFrame ?: return
    val basemap = state.osmTiles
    val overlay = frame.tiles
    if (basemap.isEmpty() && overlay.isEmpty()) return
    val lat = state.latitude ?: return
    val lon = state.longitude ?: return
    val step = state.zoomStep
    // Each layer draws at the zoom it was fetched for (they differ above the cap).
    val basemapZoom = RadarRules.basemapZoom(step)
    val radarZoom = RadarRules.radarZoom(step)
    val centreLabel = state.locationName?.let {
        stringResource(R.string.radar_centre_description, it)
    }
    val canvasModifier = centreLabel?.let { label ->
        modifier.semantics { contentDescription = label }
    } ?: modifier

    Canvas(modifier = canvasModifier) {
        // The location sits at the exact centre; every layer converts world
        // position to screen px through the same per-step world scale, so the
        // rain lands on the map at every rung of the ladder. Map, then rain.
        fun drawLayer(tiles: Map<RadarRules.TileCoord, ImageBitmap>, layerZoom: Int) {
            if (tiles.isEmpty()) return
            val (fx, fy) = RadarRules.fractionalTile(lat, lon, layerZoom)
            val tilePx = RadarRules.drawnTilePx(step, layerZoom).toFloat()
            val centreX = size.width / 2f
            val centreY = size.height / 2f
            for ((coord, image) in tiles) {
                drawImage(
                    image = image,
                    dstOffset = IntOffset(
                        (centreX + (coord.x - fx) * tilePx).roundToInt(),
                        (centreY + (coord.y - fy) * tilePx).roundToInt(),
                    ),
                    dstSize = IntSize(tilePx.roundToInt(), tilePx.roundToInt()),
                )
            }
        }
        drawLayer(basemap, basemapZoom)
        drawLayer(overlay, radarZoom)

        // The layers are all anchored to the active location, so this marks the
        // exact point the radar is centred on through every zoom step. Drawn
        // last so it sits above the tiles and below the Compose overlays.
        val markerCentre = center
        drawCircle(
            color = Color.Black.copy(alpha = 0.55f),
            radius = 12.dp.toPx(),
            center = markerCentre,
        )
        drawCircle(
            color = Color.White,
            radius = 8.dp.toPx(),
            center = markerCentre,
            style = Stroke(width = 3.dp.toPx()),
        )
        drawCircle(
            color = Color.White,
            radius = 2.dp.toPx(),
            center = markerCentre,
        )
    }
}
