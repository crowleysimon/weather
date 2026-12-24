package com.crowleysimon.weather.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarRulesTest {
    // Hand-derived: Canberra (-35.2833, 149.2167) at z7 → x=117.0548, y=77.4227
    private val canberraLat = -35.2833
    private val canberraLon = 149.2167

    @Test
    fun fractionalTile_matches_known_values() {
        val (x, y) = RadarRules.fractionalTile(canberraLat, canberraLon, 7)
        assertEquals(117.0548, x, 0.001)
        assertEquals(77.4227, y, 0.001)
    }

    @Test
    fun visibleTiles_480x640_covers_centre_with_six_tiles() {
        val tiles = RadarRules.visibleTiles(
            centerLat = canberraLat,
            centerLon = canberraLon,
            z = 7,
            widthPx = 480,
            heightPx = 640,
            tilePx = 256,
        )
        assertEquals(6, tiles.size)
        assertTrue(RadarRules.TileCoord(7, 117, 77) in tiles)
        assertEquals(setOf(116, 117), tiles.map { it.x }.toSet())
        assertEquals(setOf(76, 77, 78), tiles.map { it.y }.toSet())
    }

    @Test
    fun visibleTiles_clamps_y_within_the_world() {
        val tiles = RadarRules.visibleTiles(
            centerLat = 85.0,
            centerLon = canberraLon,
            z = 7,
            widthPx = 480,
            heightPx = 640,
        )
        assertTrue(tiles.all { it.y in 0..127 })
        assertEquals(0, tiles.minOf { it.y })
    }

    @Test
    fun visibleTiles_wraps_x_across_the_date_line() {
        val tiles = RadarRules.visibleTiles(
            centerLat = canberraLat,
            centerLon = 179.9,
            z = 7,
            widthPx = 480,
            heightPx = 640,
        )
        assertTrue(tiles.all { it.x in 0..127 })
        assertTrue("expected a wrapped tile at x=0", tiles.any { it.x == 0 })
        assertTrue(tiles.any { it.x == 127 })
    }

    @Test
    fun frames_within_budget_caps_at_the_rate_limit_headroom() {
        // 13 frames × 12 tiles + 12 OSM = 168 requests: six frames fit 90.
        // Use the 128 px decode here so this test isolates the request cap.
        assertEquals(6, RadarRules.framesWithinBudget(
            availableFrames = 13, tilesPerFrame = 12, osmTiles = 12, decodedTileBytes = 128L * 128 * 4,
        ))
        // A small grid fits the whole 2 h loop under both bounds.
        assertEquals(13, RadarRules.framesWithinBudget(
            availableFrames = 13, tilesPerFrame = 6, osmTiles = 6, decodedTileBytes = 128L * 128 * 4,
        ))
        // Never fetch a grid that cannot fit either resource budget.
        assertEquals(0, RadarRules.framesWithinBudget(availableFrames = 13, tilesPerFrame = 500, osmTiles = 500))
        assertEquals(0, RadarRules.framesWithinBudget(availableFrames = 0, tilesPerFrame = 6, osmTiles = 6))
    }

    @Test
    fun rainViewerTileUrl_is_exact() {
        val url = RadarRules.rainViewerTileUrl(
            host = "https://tilecache.rainviewer.com",
            framePath = "/v2/radar/abc123",
            tile = RadarRules.TileCoord(7, 117, 77),
        )
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/abc123/256/7/117/77/0/1_1.png",
            url,
        )
    }

    @Test
    fun osmTileUrl_is_exact() {
        assertEquals(
            "https://tile.openstreetmap.org/7/117/77.png",
            RadarRules.osmTileUrl(RadarRules.TileCoord(7, 117, 77)),
        )
    }

    @Test
    fun zoom_cap_is_seven() {
        assertEquals(7, RadarRules.MAX_ZOOM)
    }

    @Test
    fun zoom_steps_clamp_to_the_ladder() {
        assertEquals(-3, RadarRules.stepZoom(RadarRules.ZOOM_STEP_MIN, -1))
        assertEquals(2, RadarRules.stepZoom(RadarRules.ZOOM_STEP_MAX, 1))
        assertEquals(1, RadarRules.stepZoom(0, 1))
        assertEquals(-1, RadarRules.stepZoom(0, -1))
        assertEquals(0, RadarRules.stepZoom(0, 0))
        assertEquals(-3, RadarRules.stepZoom(-3, 0))
    }

    @Test
    fun each_step_maps_to_its_tile_grid() {
        // step, basemap zoom (OSM follows the ladder), radar zoom (RainViewer caps at 7),
        // radar source tile size (512 doubles density above the cap)
        val ladder = listOf(
            Triple(-3, 4 to 4, 256),
            Triple(0, 7 to 7, 256),
            Triple(1, 8 to 7, 512),
            Triple(2, 9 to 7, 512),
        )
        for ((step, zooms, tilePx) in ladder) {
            assertEquals("basemap z at step $step", zooms.first, RadarRules.basemapZoom(step))
            assertEquals("radar z at step $step", zooms.second, RadarRules.radarZoom(step))
            assertEquals("radar tile px at step $step", tilePx, RadarRules.radarTilePx(step))
        }
    }

    @Test
    fun drawn_sizes_keep_both_layers_on_one_world_scale() {
        // Every layer draws at native size for its zoom; where the radar source is
        // smaller than the world scale needs (z7 cap), it upscales instead.
        assertEquals(256, RadarRules.drawnTilePx(0, RadarRules.basemapZoom(0)))
        assertEquals(256, RadarRules.drawnTilePx(2, RadarRules.basemapZoom(2)))
        assertEquals(256, RadarRules.drawnTilePx(-3, RadarRules.radarZoom(-3)))
        assertEquals(512, RadarRules.drawnTilePx(1, RadarRules.radarZoom(1)))
        assertEquals(1024, RadarRules.drawnTilePx(2, RadarRules.radarZoom(2)))

        // Invariant: both layers of a step share one world scale, so rain lands
        // exactly on the map. Measured as px per z9-tile (9 - z is never negative
        // on this ladder: the highest layer zoom is z9).
        for (step in RadarRules.ZOOM_STEP_MIN..RadarRules.ZOOM_STEP_MAX) {
            fun pxPerZ9Tile(z: Int) = RadarRules.drawnTilePx(step, z) / (1 shl (9 - z))

            assertEquals(
                "world scale mismatch at step $step",
                pxPerZ9Tile(RadarRules.basemapZoom(step)),
                pxPerZ9Tile(RadarRules.radarZoom(step)),
            )
        }
    }
}
