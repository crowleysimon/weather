package com.crowleysimon.weather.network

/** Tile-bytes seam: disk-cached in production, fakeable in tests. */
interface TileSource {
    suspend fun fetch(url: String): ByteArray?
    suspend fun clearCache()
}
