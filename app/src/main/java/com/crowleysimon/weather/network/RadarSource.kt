package com.crowleysimon.weather.network

/** Radar metadata seam so the radar screen is testable without a network. */
fun interface RadarSource {
    suspend fun weatherMaps(): RadarMaps
}
