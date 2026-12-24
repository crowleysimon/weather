package com.crowleysimon.weather.data

import java.time.Instant
import java.time.ZoneId

/**
 * Rain-chance projections over the location's local days. Windows come from local
 * day boundaries rather than fixed 24-hour arithmetic, so DST changes and
 * non-UTC zones select the same rows the Week screen shows.
 */
object RainChances {
    data class Projection(
        /** Highest rain chance for the location's current local day; null without a row. */
        val todayPct: Int?,
        /** Highest rain chance across tomorrow..day+3; null when no row falls in it. */
        val next3DaysPct: Int?,
    )

    /** Highest daily rain probability (0–100) for today and for the three days after. */
    fun todayAndNext3Days(daily: List<DailyEntity>, now: Instant, zone: ZoneId): Projection {
        val today = now.atZone(zone).toLocalDate()
        val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val windowEnd = today.plusDays(4).atStartOfDay(zone).toInstant().toEpochMilli()

        val todayPct = daily
            .firstOrNull { it.dateEpochMs in todayStart until tomorrowStart }
            ?.precipProbabilityMaxPct
        val next3DaysPct = daily
            .filter { it.dateEpochMs in tomorrowStart until windowEnd }
            .mapNotNull { it.precipProbabilityMaxPct }
            .maxOrNull()

        return Projection(todayPct, next3DaysPct)
    }
}
