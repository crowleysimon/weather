package com.crowleysimon.weather.network

import com.crowleysimon.weather.data.GeoResult
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Open-Meteo forecast + geocoding (free, keyless). The only geocoding filter is
 * `countryCode=AU` — this app is Australia-focused by design (spec §2).
 */
@Singleton
class OpenMeteoClient @Inject constructor(
    private val client: OkHttpClient,
) : ForecastSource, PlaceSearch {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override suspend fun forecast(latitude: Double, longitude: Double, timezone: String): OpenMeteoForecast =
        withContext(Dispatchers.IO) {
            val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
                .addQueryParameter("latitude", latitude.toString())
                .addQueryParameter("longitude", longitude.toString())
                .addQueryParameter(
                    "current",
                    "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation," +
                        "weather_code,wind_speed_10m,wind_direction_10m,is_day",
                )
                .addQueryParameter(
                    "hourly",
                    "temperature_2m,precipitation_probability,precipitation,weather_code,is_day",
                )
                .addQueryParameter(
                    "daily",
                    "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum," +
                        "precipitation_probability_max",
                )
                .addQueryParameter("forecast_days", "7")
                .addQueryParameter("timezone", timezone)
                .build()
            get(url.toString(), OpenMeteoForecast.serializer())
        }

    override suspend fun search(query: String): List<GeoResult> = withContext(Dispatchers.IO) {
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query)
            .addQueryParameter("count", "8")
            .addQueryParameter("language", "en")
            .addQueryParameter("format", "json")
            .addQueryParameter("countryCode", "AU")
            .build()
        get(url.toString(), GeocodeResponse.serializer()).results.orEmpty().map { hit ->
            GeoResult(
                name = hit.name,
                admin1 = hit.admin1,
                latitude = hit.latitude,
                longitude = hit.longitude,
                timezone = hit.timezone,
                admin2 = hit.admin2,
            )
        }
        // Rows are indistinguishable if they render the same label (Open-Meteo
        // returns e.g. a PPLX suburb and the AIRP airport both as "Melbourne
        // Airport, Victoria · Hume"). Keep the API's preferred first hit so the
        // list never offers two numbered rows that save different coordinates
        // under one name.
        .distinctBy { it.displayLabel }
    }

    private fun <T> get(url: String, serializer: KSerializer<T>): T {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw NetworkRequestException(
                        "Open-Meteo HTTP ${response.code}",
                        retryable = isRetryableHttp(response.code),
                    )
                }
                return json.decodeLimitedResponse(serializer, response.body, MAX_RESPONSE_BYTES)
            }
        } catch (e: NetworkRequestException) {
            throw e
        } catch (payloadFailure: Exception) {
            if (payloadFailure.hasPayloadTooLargeCause()) {
                throw NetworkRequestException("Oversized Open-Meteo response", false, payloadFailure)
            }
            if (payloadFailure is IOException) {
                throw NetworkRequestException("Open-Meteo transport failure", retryable = true, cause = payloadFailure)
            }
            throw payloadFailure
        }
    }

    companion object {
        internal const val MAX_RESPONSE_BYTES = 2L * 1024 * 1024
    }
}
