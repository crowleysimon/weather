package com.crowleysimon.weather.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Open-Meteo forecast response (partial: only the fields the app requests).
 * Times are local ISO strings without offset; combine with [timezone] to get
 * epoch values (DST-safe — never use [utcOffsetSeconds] for date math).
 */
@Serializable
data class OpenMeteoForecast(
    val latitude: Double,
    val longitude: Double,
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Long,
    val timezone: String,
    val current: CurrentBlock? = null,
    val hourly: HourlyBlock? = null,
    val daily: DailyBlock? = null,
)

@Serializable
data class CurrentBlock(
    val time: String,
    @SerialName("temperature_2m") val temperature2m: Double,
    @SerialName("apparent_temperature") val apparentTemperature: Double,
    @SerialName("relative_humidity_2m") val relativeHumidity2m: Int,
    val precipitation: Double?,
    @SerialName("weather_code") val weatherCode: Int,
    @SerialName("wind_speed_10m") val windSpeed10m: Double,
    @SerialName("wind_direction_10m") val windDirection10m: Int,
    @SerialName("is_day") val isDay: Int?,
)

@Serializable
data class HourlyBlock(
    val time: List<String>,
    @SerialName("temperature_2m") val temperature2m: List<Double>,
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?>,
    val precipitation: List<Double?>,
    @SerialName("weather_code") val weatherCode: List<Int?>,
    @SerialName("is_day") val isDay: List<Int?>,
)

@Serializable
data class DailyBlock(
    val time: List<String>,
    @SerialName("weather_code") val weatherCode: List<Int?>,
    @SerialName("temperature_2m_max") val temperature2mMax: List<Double>,
    @SerialName("temperature_2m_min") val temperature2mMin: List<Double>,
    @SerialName("precipitation_sum") val precipitationSum: List<Double?>,
    @SerialName("precipitation_probability_max") val precipitationProbabilityMax: List<Int?>,
)

// Geocoding

@Serializable
data class GeocodeResponse(
    val results: List<GeocodeHit>? = null,
)

@Serializable
data class GeocodeHit(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    @SerialName("country_code") val countryCode: String? = null,
    val admin1: String? = null,
    val admin2: String? = null,
    val timezone: String,
)
