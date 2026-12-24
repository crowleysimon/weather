package com.crowleysimon.weather.ui.screens.radar

import com.crowleysimon.weather.network.TileBitmapDecoder
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.RadarRules
import com.crowleysimon.weather.di.IoDispatcher
import com.crowleysimon.weather.network.RadarFrame
import com.crowleysimon.weather.network.RadarMaps
import com.crowleysimon.weather.network.RadarSource
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class RadarStatus { LOADING, READY, ERROR, NO_FRAMES, NO_LOCATION }

data class RadarFrameData(
    val timeSec: Long,
    val tiles: Map<RadarRules.TileCoord, ImageBitmap>,
)

data class RadarUiState(
    val status: RadarStatus = RadarStatus.LOADING,
    val locationName: String? = null,
    val timezone: String? = null,
    val frames: List<RadarFrameData> = emptyList(),
    val osmTiles: Map<RadarRules.TileCoord, ImageBitmap> = emptyMap(),
    val frameIndex: Int = 0,
    val playing: Boolean = false,
    val zoomStep: Int = RadarRules.DEFAULT_ZOOM_STEP,
    val tilesLoading: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val currentFrame: RadarFrameData? get() = frames.getOrNull(frameIndex)
}

@HiltViewModel
class RadarViewModel @Inject constructor(
    locations: LocationRepository,
    settings: SettingsStore,
    private val radar: RadarSource,
    private val tiles: TileSource,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val mutations = MutableStateFlow(RadarUiState())
    val state: StateFlow<RadarUiState> = mutations

    private var loadJob: Job? = null
    private var lastLocation: LocationEntity? = null

    /**
     * The canvas the screen actually laid out, in px. Tile selection must cover
     * this, not a fixed target screen: the family's devices differ (the Doov is
     * 480×640; the Qin F22Pro is 640×960) and a grid sized for the smaller one
     * leaves black bands down the sides of the larger canvas.
     */
    private var viewportWidthPx = 0
    private var viewportHeightPx = 0

    /** Metadata for refetches: the frame list and host stay fixed while zooming. */
    private var loadedMaps: RadarMaps? = null
    private var frameSpecs: List<RadarFrame> = emptyList()
    private var requestsMade = 0

    /** The step a refetch is targeting, so rapid keypresses chain instead of stalling. */
    private var pendingZoomStep: Int? = null

    private val activeLocation = locations.observeActive(settings.activeLocationId)

    init {
        viewModelScope.launch {
            activeLocation.collect { location -> load(location) }
        }
    }

    fun retry() {
        lastLocation?.let { load(it) }
    }

    /**
     * Called by the screen when its radar canvas is measured — from a box composed
     * in every state, so the opening load is in flight before the canvas exists and
     * picks the size up itself instead of fetching the fallback grid first. Tiles
     * already on screen are kept when they cover the new size; otherwise the view
     * is refetched.
     */
    fun onCanvasSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (width == viewportWidthPx && height == viewportHeightPx) return
        viewportWidthPx = width
        viewportHeightPx = height
        val state = mutations.value
        val location = lastLocation ?: return
        if (state.status == RadarStatus.READY && !basemapCovers(state, location, width, height)) {
            load(location)
        }
    }

    /** Whether the resident basemap grid would cover a [widthPx] × [heightPx] canvas. */
    private fun basemapCovers(
        state: RadarUiState,
        location: LocationEntity,
        widthPx: Int,
        heightPx: Int,
    ): Boolean {
        val lat = state.latitude ?: return false
        val lon = state.longitude ?: return false
        val z = RadarRules.basemapZoom(state.zoomStep)
        val (fx, fy) = RadarRules.fractionalTile(lat, lon, z)
        val tilePx = RadarRules.drawnTilePx(state.zoomStep, z).toFloat()
        val tiles = state.osmTiles.keys
        if (tiles.isEmpty()) return false
        val left = (tiles.minOf { it.x } - fx) * tilePx
        val right = (tiles.maxOf { it.x } + 1 - fx) * tilePx
        val top = (tiles.minOf { it.y } - fy) * tilePx
        val bottom = (tiles.maxOf { it.y } + 1 - fy) * tilePx
        return -left >= widthPx / 2f && right >= widthPx / 2f &&
            -top >= heightPx / 2f && bottom >= heightPx / 2f
    }

    fun togglePlaying() {
        mutations.value = mutations.value.copy(playing = !mutations.value.playing)
    }

    fun step(delta: Int) {
        val state = mutations.value
        if (state.frames.isEmpty()) return
        val next = Math.floorMod(state.frameIndex + delta, state.frames.size)
        mutations.value = state.copy(frameIndex = next, playing = false)
    }

    /**
     * Moves one rung up (+1, closer) or down (-1, wider) the zoom ladder and
     * refetches both layers for the new step. The current view stays on screen
     * until the new basemap and newest frame land; older frames then prepend
     * behind it. A step whose radar tiles all fail keeps the current view and step.
     */
    fun zoom(delta: Int) {
        val current = mutations.value
        if (current.status != RadarStatus.READY) return
        val location = lastLocation ?: return
        val maps = loadedMaps ?: return
        if (maps.pastFrames.isEmpty()) return
        val from = pendingZoomStep ?: current.zoomStep
        val next = RadarRules.stepZoom(from, delta)
        if (next == from) return // already at this end of the ladder
        if (next == current.zoomStep) {
            // Pressed back to the step already showing: drop any pending fetch.
            loadJob?.cancel()
            pendingZoomStep = null
            mutations.value = mutations.value.copy(tilesLoading = false)
            return
        }
        // Capture the frame the user is currently looking at before rebuilding the
        // loop, so the same timestamp stays on screen across the zoom instead of
        // snapping back to the newest frame.
        val targetTimeSec = current.currentFrame?.timeSec
        pendingZoomStep = next
        mutations.value = mutations.value.copy(tilesLoading = true)
        val retained = current.copy(
            frames = listOfNotNull(current.currentFrame),
            frameIndex = 0,
            tilesLoading = true,
        )
        val remainingMemory = RadarRules.MAX_RESIDENT_BITMAP_BYTES - residentBytes(retained)
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // A completed request belongs to the old viewport. Budget this complete
            // target grid, rather than permanently denying later rungs after 90 calls.
            requestsMade = 0
            val sets = visibleTileSets(location, next)
            // Do not capture `current` in this coroutine: after publication only
            // the visible frame remains reachable, so its siblings can be freed
            // before the replacement grid is decoded.
            mutations.value = retained
            val frameCount = RadarRules.framesWithinBudget(
                maps.pastFrames.size,
                osmTiles = sets.basemap.size,
                tilesPerFrame = sets.radar.size,
                budget = RadarRules.REQUEST_BUDGET,
                decodedTileBytes = radarTileBytes(next),
                residentBitmapBudgetBytes = remainingMemory,
            )
            if (frameCount == 0) {
                pendingZoomStep = null
                mutations.value = mutations.value.copy(tilesLoading = false)
                return@launch
            }
            val specs = maps.pastFrames.takeLast(frameCount)
            // Do not destroy a working loop before its replacement paints. Publishing
            // the first new frame releases the old loop and keeps the state bounded.
            val osm = fetchBasemap(sets.basemap)
            currentCoroutineContext().ensureActive()

            // Newest first here too: a zoom keypress is answered by the new
            // basemap and the newest frame, not by the whole loop. Each older
            // frame is prepended as it arrives, with the index tracking the
            // timestamp that was on screen (or the nearest available frame).
            var frames: List<RadarFrameData> = emptyList()
            var painted = false
            for (spec in specs.asReversed()) {
                currentCoroutineContext().ensureActive()
                val frame = fetchFrame(maps, spec, sets.radar, next)
                currentCoroutineContext().ensureActive()
                frames = listOf(frame) + frames
                if (!painted) {
                    // An empty overlay paints nothing; wait for a frame with tiles.
                    if (frame.tiles.isEmpty()) continue
                    mutations.value = mutations.value.copy(
                        zoomStep = next,
                        osmTiles = osm,
                        frames = frames,
                        frameIndex = frameIndexFor(frames, targetTimeSec),
                        tilesLoading = false,
                    )
                    painted = true
                } else {
                    mutations.value = mutations.value.copy(
                        frames = frames,
                        frameIndex = frameIndexFor(frames, targetTimeSec),
                    )
                }
            }
            if (painted) frameSpecs = specs
            mutations.value = mutations.value.copy(tilesLoading = false)
            pendingZoomStep = null
        }
    }

    private fun radarTileBytes(zoomStep: Int): Long =
        if (zoomStep > 0) RadarRules.MAX_DECODED_TILE_BYTES else RadarRules.DEFAULT_MEMORY_TILE_BYTES

    private fun residentBytes(state: RadarUiState): Long =
        state.osmTiles.size * RadarRules.DEFAULT_MEMORY_TILE_BYTES +
            state.frames.sumOf { it.tiles.size.toLong() } * radarTileBytes(state.zoomStep)

    /**
     * Index of the frame whose timestamp matches [targetTimeSec] in [frames], or,
     * when that timestamp is unavailable in the (possibly still-growing) zoomed
     * loop, the index of the nearest frame by time. Keeps the displayed read time
     * honest during and after a zoom.
     */
    private fun frameIndexFor(frames: List<RadarFrameData>, targetTimeSec: Long?): Int {
        if (frames.isEmpty()) return 0
        if (targetTimeSec == null) return frames.lastIndex.coerceAtLeast(0)
        val exact = frames.indexOfFirst { it.timeSec == targetTimeSec }
        if (exact >= 0) return exact
        var best = 0
        var bestDelta = Long.MAX_VALUE
        for (i in frames.indices) {
            val delta = kotlin.math.abs(frames[i].timeSec - targetTimeSec)
            if (delta < bestDelta) {
                bestDelta = delta
                best = i
            }
        }
        return best
    }

    /** Called by the screen's 500 ms ticker while playing. */
    fun advance() {
        val state = mutations.value
        if (!state.playing || state.frames.isEmpty()) return
        mutations.value = state.copy(frameIndex = (state.frameIndex + 1) % state.frames.size)
    }

    private fun load(location: LocationEntity?) {
        loadJob?.cancel()
        lastLocation = location
        if (location == null) {
            loadedMaps = null
            frameSpecs = emptyList()
            requestsMade = 0
            mutations.value = RadarUiState(status = RadarStatus.NO_LOCATION)
            return
        }
        requestsMade = 0
        loadJob = viewModelScope.launch {
            mutations.value = RadarUiState(
                status = RadarStatus.LOADING,
                locationName = location.name,
                timezone = location.timezone,
            )
            val maps = try {
                radar.weatherMaps()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutations.value = RadarUiState(
                    status = RadarStatus.ERROR,
                    locationName = location.name,
                    timezone = location.timezone,
                )
                return@launch
            }
            currentCoroutineContext().ensureActive()
            if (maps.pastFrames.isEmpty()) {
                mutations.value = RadarUiState(
                    status = RadarStatus.NO_FRAMES,
                    locationName = location.name,
                    timezone = location.timezone,
                )
                return@launch
            }

            val step = RadarRules.DEFAULT_ZOOM_STEP
            val sets = visibleTileSets(location, step)

            // Sequential fetches on purpose: the free tier allows 100 req/min and
            // a burst is unkind to a slow radio (spec §7).
            // The full 2 h loop (13 frames) needs 13×tilesPerFrame requests; the free
            // tier allows 100/IP/minute, so fetch only the most recent frames that fit
            // the budget and loop those (typically ~1 h for a large visible grid).
            val frameCount = RadarRules.framesWithinBudget(
                availableFrames = maps.pastFrames.size,
                tilesPerFrame = sets.radar.size,
                osmTiles = sets.basemap.size,
                decodedTileBytes = radarTileBytes(step),
                budget = RadarRules.REQUEST_BUDGET - requestsMade,
            )
            if (frameCount == 0) {
                mutations.value = RadarUiState(
                    status = RadarStatus.ERROR,
                    locationName = location.name,
                    timezone = location.timezone,
                )
                return@launch
            }
            val specs = maps.pastFrames.takeLast(frameCount)
            val osm = fetchBasemap(sets.basemap)
            loadedMaps = maps
            frameSpecs = specs
            pendingZoomStep = null

            // Newest first: the current rain paints as soon as it lands, while the
            // older frames of the loop are still in flight. Each older frame is
            // prepended when it arrives, so the list stays oldest → newest and the
            // index moves with it — the frame on screen keeps its time while the
            // loop grows behind it.
            var frames: List<RadarFrameData> = emptyList()
            var painted = false
            for (spec in specs.asReversed()) {
                currentCoroutineContext().ensureActive()
                val frame = fetchFrame(maps, spec, sets.radar, step)
                currentCoroutineContext().ensureActive()
                frames = listOf(frame) + frames
                if (!painted) {
                    // An empty overlay paints nothing; wait for a frame with tiles.
                    if (frame.tiles.isEmpty()) continue
                    mutations.value = readyState(location, step, frames, osm, frameIndex = 0).copy(
                        tilesLoading = specs.size > 1,
                    )
                    painted = true
                } else {
                    mutations.value = mutations.value.copy(
                        frames = frames,
                        frameIndex = mutations.value.frameIndex + 1,
                    )
                }
            }
            if (!painted) {
                mutations.value = RadarUiState(
                    status = RadarStatus.ERROR,
                    locationName = location.name,
                    timezone = location.timezone,
                )
            } else {
                mutations.value = mutations.value.copy(tilesLoading = false)
            }
        }
    }

    /** The state that paints [frames] from [frameIndex], with the loop running. */
    private fun readyState(
        location: LocationEntity,
        step: Int,
        frames: List<RadarFrameData>,
        osmTiles: Map<RadarRules.TileCoord, ImageBitmap>,
        frameIndex: Int,
    ): RadarUiState = RadarUiState(
        status = RadarStatus.READY,
        locationName = location.name,
        timezone = location.timezone,
        frames = frames,
        osmTiles = osmTiles,
        frameIndex = frameIndex,
        playing = true,
        zoomStep = step,
        latitude = location.latitude,
        longitude = location.longitude,
    )

    private data class VisibleTileSets(
        val basemap: List<RadarRules.TileCoord>,
        val radar: List<RadarRules.TileCoord>,
    )

    /** The tile sets covering the viewport for one rung of the zoom ladder. */
    private fun visibleTileSets(location: LocationEntity, zoomStep: Int): VisibleTileSets {
        val radarZ = RadarRules.radarZoom(zoomStep)
        // The screen's measured canvas, or the target fallback until it reports.
        val widthPx = viewportWidthPx.takeIf { it > 0 } ?: VIEWPORT_WIDTH_PX
        val heightPx = viewportHeightPx.takeIf { it > 0 } ?: VIEWPORT_HEIGHT_PX
        return VisibleTileSets(
            basemap = RadarRules.visibleTiles(
                centerLat = location.latitude,
                centerLon = location.longitude,
                z = RadarRules.basemapZoom(zoomStep),
                widthPx = widthPx,
                heightPx = heightPx,
                tilePx = RadarRules.TILE_PX,
            ),
            radar = RadarRules.visibleTiles(
                centerLat = location.latitude,
                centerLon = location.longitude,
                z = radarZ,
                widthPx = widthPx,
                heightPx = heightPx,
                // Above the cap the radar draws larger than 256 px tiles, so fewer,
                // bigger source tiles cover the same viewport.
                tilePx = RadarRules.drawnTilePx(zoomStep, radarZ),
            ),
        )
    }

    private suspend fun fetchBasemap(
        coords: List<RadarRules.TileCoord>,
    ): Map<RadarRules.TileCoord, ImageBitmap> {
        val decoded = mutableMapOf<RadarRules.TileCoord, ImageBitmap>()
        for (tile in coords) {
            currentCoroutineContext().ensureActive()
            requestsMade++
            val bytes = tiles.fetch(RadarRules.osmTileUrl(tile))
            currentCoroutineContext().ensureActive()
            TileBitmapDecoder.decode(bytes ?: continue, 128)?.asImageBitmap()?.let { decoded[tile] = it }
        }
        return decoded
    }

    private suspend fun fetchFrame(
        maps: RadarMaps,
        spec: RadarFrame,
        radarTiles: List<RadarRules.TileCoord>,
        zoomStep: Int,
    ): RadarFrameData {
        val decoded = mutableMapOf<RadarRules.TileCoord, ImageBitmap>()
        for (tile in radarTiles) {
            currentCoroutineContext().ensureActive()
            requestsMade++
            val bytes = tiles.fetch(
                RadarRules.rainViewerTileUrl(
                    host = maps.host,
                    framePath = spec.path,
                    tile = tile,
                    sizePx = RadarRules.radarTilePx(zoomStep),
                ),
            )
            currentCoroutineContext().ensureActive()
            bytes?.decodeAt(zoomStep, sourcePx = RadarRules.radarTilePx(zoomStep))?.let { decoded[tile] = it }
        }
        return RadarFrameData(timeSec = spec.timeSec, tiles = decoded)
    }

    /**
     * At step ≤ 0 keep the 128 px decode (the memory discipline from the spec: those
     * rungs draw the rain scaled up anyway). At the default rung and above, decode at
     * the source's native density — that density is the point of the close rungs, and
     * only 4–6 radar tiles cover the viewport at each of them. The cost is resident
     * bitmaps: a full loop at 512 px is ~50 MB on a 480 px canvas and ~65 MB on a
     * 640 px one, against ~5 MB at 128 px. That is a deliberate trade for legible
     * nearby rain, not the free default it used to be; walk wave 10's memory item
     * before pushing the density or the ladder any further.
     */
    private fun ByteArray.decodeAt(zoomStep: Int, sourcePx: Int): ImageBitmap? =
        TileBitmapDecoder.decode(this, if (zoomStep > 0) sourcePx else MAX_DECODED_TILE_PX)
            ?.asImageBitmap()

    companion object {
        const val VIEWPORT_WIDTH_PX = 480
        const val VIEWPORT_HEIGHT_PX = 640
        const val FRAME_INTERVAL_MS = 500L
        // Decode cap for the zoomed-out rungs, where the rain draws at 256 px per source
        // tile: 128 keeps ~5 MB of loop bitmaps resident instead of ~21 MB on a
        // small-heap device. The default rung decodes at native density instead — see
        // decodeAt.
        const val MAX_DECODED_TILE_PX = 128
    }
}
