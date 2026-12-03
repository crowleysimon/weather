package com.crowleysimon.weather.data

/** A place returned by Open-Meteo geocoding, filtered to Australia. */
data class GeoResult(
    val name: String,
    val admin1: String?,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val admin2: String? = null,
) {
    /** The one line a search row shows for this place. */
    val displayLabel: String
        get() {
            val place = admin1?.let { "$name, $it" } ?: name
            val district = admin2?.takeIf { it.isNotBlank() && it != name && it != admin1 }
            return district?.let { "$place · $it" } ?: place
        }
}
