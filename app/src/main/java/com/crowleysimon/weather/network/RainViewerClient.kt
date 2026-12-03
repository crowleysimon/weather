package com.crowleysimon.weather.network

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class RadarFrame(val timeSec: Long, val path: String)

data class RadarMaps(val host: String, val pastFrames: List<RadarFrame>)

@Serializable
private data class WeatherMapsResponse(
    val host: String,
    val radar: RadarBlock = RadarBlock(),
)

@Serializable
private data class RadarBlock(
    val past: List<RadarFrameDto> = emptyList(),
)

@Serializable
private data class RadarFrameDto(
    val time: Long,
    val path: String,
)

/**
 * RainViewer's free Weather Maps API: past radar frames only (2 h, 10-minute
 * steps, no nowcast since the 2026-01-01 free-tier change — spec §2). A non-empty
 * `nowcast` is deliberately ignored.
 */
@Singleton
class RainViewerClient @Inject constructor(
    private val client: OkHttpClient,
) : RadarSource {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun weatherMaps(): RadarMaps = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.rainviewer.com/public/weather-maps.json")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("RainViewer HTTP ${response.code}")
            val body = json.decodeFromString<WeatherMapsResponse>(response.body.string())
            RadarMaps(
                host = body.host,
                pastFrames = body.radar.past.map { RadarFrame(timeSec = it.time, path = it.path) },
            )
        }
    }
}
