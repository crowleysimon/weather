package com.crowleysimon.weather.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.crowleysimon.weather.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Display formatting from numeric input only. The unit and degree templates are string
 * resources (§5), so changing or translating them never means touching Kotlin; the time
 * labels still use fixed English patterns for v1. The compass word is a resource id for
 * the same reason.
 */
object Formatters {
    private val HOUR_FORMAT = DateTimeFormatter.ofPattern("h a", Locale.ENGLISH)
    private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    private val COMPASS_16 = intArrayOf(
        R.string.compass_n, R.string.compass_nne, R.string.compass_ne, R.string.compass_ene,
        R.string.compass_e, R.string.compass_ese, R.string.compass_se, R.string.compass_sse,
        R.string.compass_s, R.string.compass_ssw, R.string.compass_sw, R.string.compass_wsw,
        R.string.compass_w, R.string.compass_wnw, R.string.compass_nw, R.string.compass_nnw,
    )

    @Composable
    fun temperature(c: Double?): String {
        if (c == null) return stringResource(R.string.format_value_missing)
        return stringResource(R.string.format_temperature, c)
    }

    @Composable
    fun tempRange(min: Double?, max: Double?): String {
        if (min == null || max == null) return stringResource(R.string.format_value_missing)
        return stringResource(R.string.format_temp_range, max.roundToInt(), min.roundToInt())
    }

    @Composable
    fun windSpeed(kph: Double?): String {
        if (kph == null) return stringResource(R.string.format_value_missing)
        return stringResource(R.string.format_wind_speed, kph.roundToInt())
    }

    @Composable
    fun millimetres(mm: Double?): String {
        if (mm == null) return stringResource(R.string.format_value_missing)
        return stringResource(R.string.format_millimetres, mm)
    }

    @Composable
    fun percent(value: Number?): String = value?.let {
        stringResource(R.string.format_percent_value, it.toInt())
    } ?: stringResource(R.string.format_value_missing)

    @Composable
    fun percentText(value: Number?): String = if (value == null) {
        stringResource(R.string.format_value_missing)
    } else {
        "$value%"
    }

    fun compassRes(deg: Int): Int {
        val normalised = ((deg % 360) + 360) % 360
        val index = (normalised / 22.5).roundToInt() % 16
        return COMPASS_16[index]
    }

    /** Minutes since [updatedAt]; 0 when in the future (clock stepped back); -1 when never. */
    fun minutesSince(updatedAt: Long?, now: Long): Int {
        if (updatedAt == null) return -1
        return ((now - updatedAt) / 60_000L).coerceAtLeast(0L).toInt()
    }

    fun hourLabel(epochMs: Long, zoneId: ZoneId): String =
        HOUR_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zoneId)).lowercase(Locale.ENGLISH)

    fun dayLabel(epochMs: Long, zoneId: ZoneId): String =
        DAY_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))

    fun frameTime(epochSec: Long, zoneId: ZoneId): String =
        TIME_FORMAT.format(Instant.ofEpochSecond(epochSec).atZone(zoneId))
            .lowercase(Locale.ENGLISH)
}
