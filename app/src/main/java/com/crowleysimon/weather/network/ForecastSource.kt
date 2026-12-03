package com.crowleysimon.weather.network

/** Forecast seam so the refresher can be tested without a network (family §3). */
interface ForecastSource {
    suspend fun forecast(latitude: Double, longitude: Double, timezone: String): OpenMeteoForecast
}
