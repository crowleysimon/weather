package com.crowleysimon.weather.network

import com.crowleysimon.weather.data.GeoResult

/** Place-search seam so the Add location screen is testable without a network. */
fun interface PlaceSearch {
    suspend fun search(query: String): List<GeoResult>
}
