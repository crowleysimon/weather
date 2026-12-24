package com.crowleysimon.weather.data

import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/**
 * Pure tile math for the guided radar: a zoom ladder of rungs around the RainViewer
 * free tier's z7 cap, and the grid of tiles that covers the viewport at each rung,
 * centred on the location.
 */
object RadarRules {
    const val MAX_ZOOM = 7

    /** D-pad zoom ladder: -3 (z4, continent-wide) … +2 (z9, streets under upscaled rain). */
    const val ZOOM_STEP_MIN = -3
    const val ZOOM_STEP_MAX = 2

    /**
     * The rung Radar opens on: one step in from the ladder's middle, so the basemap
     * starts at z8 and the rain as real 512 px tiles at the z7 cap — the view that
     * makes nearby rain readable against the location's marker.
     */
    const val DEFAULT_ZOOM_STEP = 1

    data class TileCoord(val z: Int, val x: Int, val y: Int)

    /** Moves [current] by [delta] and clamps to the ladder. */
    fun stepZoom(current: Int, delta: Int): Int = (current + delta).coerceIn(ZOOM_STEP_MIN, ZOOM_STEP_MAX)

    /** OSM basemap zoom: follows the ladder one-for-one (z4 … z9). */
    fun basemapZoom(zoomStep: Int): Int = MAX_ZOOM + zoomStep

    /** RainViewer zoom: real tiles up to the free-tier cap of [MAX_ZOOM]. */
    fun radarZoom(zoomStep: Int): Int = (MAX_ZOOM + zoomStep).coerceAtMost(MAX_ZOOM)

    /**
     * Source tile density: above the cap the free tier serves real 512 px tiles at
     * z7 (verified), doubling the genuine radar detail for the first zoom-in step.
     */
    fun radarTilePx(zoomStep: Int): Int = if (zoomStep > 0) 512 else 256

    /**
     * On-screen size of one [layerZoom] tile at [zoomStep], in px. World scale is
     * 256·2^zoomStep px per z7-tile span, so every layer of a step shares one scale
     * (rain lands on the map) and layers above their native density upscale here.
     */
    fun drawnTilePx(zoomStep: Int, layerZoom: Int): Int {
        val shift = zoomStep + MAX_ZOOM - layerZoom
        return if (shift >= 0) TILE_PX shl shift else TILE_PX shr -shift
    }

    /** Standard Web Mercator fractional tile coordinates (x west→east, y north→south). */
    fun fractionalTile(latDeg: Double, lonDeg: Double, z: Int): Pair<Double, Double> {
        val n = 1 shl z
        val x = (lonDeg + 180.0) / 360.0 * n
        val y = (1.0 - asinh(tan(Math.toRadians(latDeg))) / Math.PI) / 2.0 * n
        return x to y
    }

    /** Every tile needed to cover a widthPx × heightPx viewport centred on a point. */
    fun visibleTiles(
        centerLat: Double,
        centerLon: Double,
        z: Int,
        widthPx: Int,
        heightPx: Int,
        tilePx: Int = 256,
    ): List<TileCoord> {
        if (z !in 0..30 || widthPx <= 0 || heightPx <= 0 || tilePx <= 0) return emptyList()
        val n = 1 shl z
        val (fx, fy) = fractionalTile(centerLat, centerLon, z)
        val halfW = widthPx / (2.0 * tilePx)
        val halfH = heightPx / (2.0 * tilePx)
        val minX = floor(fx - halfW).toInt()
        val maxX = floor(fx + halfW).toInt()
        val minY = floor(fy - halfH).toInt().coerceIn(0, n - 1)
        val maxY = floor(fy + halfH).toInt().coerceIn(0, n - 1)
        val columns = maxX.toLong() - minX + 1
        val rows = maxY.toLong() - minY + 1
        if (columns * rows > MAX_TILES_PER_FRAME) return emptyList()
        val tiles = mutableListOf<TileCoord>()
        // Budget the complete grid before fetching either layer. Returning a
        // truncated coordinate list here would make an oversized viewport look
        // affordable and paint an incomplete radar frame.
        for (x in minX..maxX) {
            for (y in minY..maxY) {
                tiles += TileCoord(z, Math.floorMod(x, n), y)
            }
        }
        return tiles
    }

    fun rainViewerTileUrl(
        host: String,
        framePath: String,
        tile: TileCoord,
        sizePx: Int = 256,
        color: Int = 0,
        options: String = "1_1",
    ): String = "$host$framePath/$sizePx/${tile.z}/${tile.x}/${tile.y}/$color/$options.png"

    fun osmTileUrl(tile: TileCoord): String =
        "https://tile.openstreetmap.org/${tile.z}/${tile.x}/${tile.y}.png"

    /**
     * How many of the most recent frames fit the free tier's request budget:
     * 100 req/IP/min, minus the basemap, with headroom. The loop then plays the
     * newest [framesWithinBudget] frames (typically 1 h; the full 2 h only when the
     * visible grid is small).
     */
    fun framesWithinBudget(
        availableFrames: Int,
        tilesPerFrame: Int,
        osmTiles: Int,
        budget: Int = REQUEST_BUDGET,
        decodedTileBytes: Long = 512L * 512 * 4,
        residentBitmapBudgetBytes: Long = MAX_RESIDENT_BITMAP_BYTES,
    ): Int {
        if (availableFrames <= 0 || tilesPerFrame <= 0 || tilesPerFrame > MAX_TILES_PER_FRAME ||
            osmTiles < 0 || osmTiles > MAX_TILES_PER_FRAME || budget < osmTiles ||
            decodedTileBytes <= 0 || residentBitmapBudgetBytes <= 0
        ) return 0
        val osmBytes = osmTiles.toLong() * DEFAULT_MEMORY_TILE_BYTES
        val perFrameBytes = tilesPerFrame.toLong() * decodedTileBytes
        if (osmBytes > residentBitmapBudgetBytes || perFrameBytes > residentBitmapBudgetBytes) return 0
        val requestFit = ((budget - osmTiles) / tilesPerFrame).coerceAtLeast(0)
        val memoryFit = ((residentBitmapBudgetBytes - osmBytes) / perFrameBytes).coerceAtLeast(0)
        return minOf(availableFrames, requestFit, memoryFit.toInt())
    }

    const val MAX_TILES_PER_FRAME = 90
    const val REQUEST_BUDGET = 90
    const val MAX_RESIDENT_BITMAP_BYTES = 24L * 1024 * 1024
    /** The basemap decoder's actual 128 × 128 ARGB footprint. */
    const val DEFAULT_MEMORY_TILE_BYTES = 128L * 128 * 4
    const val MAX_DECODED_TILE_BYTES = 512L * 512 * 4

    /** Tile edge length the whole ladder is scaled against. */
    const val TILE_PX = 256
}
