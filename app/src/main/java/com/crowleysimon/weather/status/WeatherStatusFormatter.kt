package com.crowleysimon.weather.status

import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.ui.screens.home.HomeViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Concise glanceable weather summary persisted for [WeatherStatusProvider]. */
data class WeatherStatusSnapshot(
    val text: String,
    val tempLabel: String,
    val nextRainLabel: String?,
    val updatedAtMs: Long,
)

/**
 * Pure formatting helper producing concise status strings for a 480x640 launcher strip.
 *
 * Examples:
 * - Wet: `tempLabel = "18°"`, `nextRainLabel = "Rain 15:00"`, `text = "18° · Rain 15:00"`
 * - Dry: `tempLabel = "18°"`, `nextRainLabel = null`, `text = "18°"`
 */
object WeatherStatusFormatter {
    private val RAIN_HOUR_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    fun format(
        temperatureC: Double,
        nextRainEpochMs: Long?,
        zoneId: ZoneId,
        updatedAtMs: Long,
    ): WeatherStatusSnapshot {
        val roundedTemp = temperatureC.roundToInt()
        val tempLabel = "${roundedTemp}°"
        val nextRainLabel = nextRainEpochMs?.let { epochMs ->
            val time = RAIN_HOUR_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))
            "Rain $time"
        }
        val text = if (nextRainLabel != null) {
            "$tempLabel · $nextRainLabel"
        } else {
            tempLabel
        }
        return WeatherStatusSnapshot(
            text = text,
            tempLabel = tempLabel,
            nextRainLabel = nextRainLabel,
            updatedAtMs = updatedAtMs,
        )
    }

    fun format(
        current: CurrentEntity,
        remainingHoursToday: List<HourlyEntity>,
        zoneId: ZoneId,
        rainChanceThreshold: Int = HomeViewModel.RAIN_CHANCE_THRESHOLD,
    ): WeatherStatusSnapshot {
        val nextRain = remainingHoursToday.firstOrNull {
            (it.precipProbabilityPct ?: 0) >= rainChanceThreshold
        }
        return format(
            temperatureC = current.temperatureC,
            nextRainEpochMs = nextRain?.startEpochMs,
            zoneId = zoneId,
            updatedAtMs = current.updatedAt,
        )
    }
}
