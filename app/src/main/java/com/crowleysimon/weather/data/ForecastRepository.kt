package com.crowleysimon.weather.data

import com.crowleysimon.weather.network.OpenMeteoForecast
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

@Singleton
class ForecastRepository @Inject constructor(
    private val dao: ForecastDao,
    private val clock: Clock,
) {
    fun observeCurrent(locationId: String): Flow<CurrentEntity?> = dao.observeCurrent(locationId)

    /**
     * Remaining hours of the location's local day (now → local midnight), re-evaluated
     * on a slow ticker so an app left open across local midnight rolls its window
     * instead of freezing at flow creation.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeHourlyFromNow(locationId: String, zoneId: ZoneId): Flow<List<HourlyEntity>> =
        windowTicker.flatMapLatest {
            val fromMs = clock.millis()
            val untilMs = LocalDate.now(clock.withZone(zoneId))
                .plusDays(1)
                .atStartOfDay(zoneId)
                .toInstant()
                .toEpochMilli()
            dao.observeHourly(locationId, fromMs)
                .map { rows -> rows.filter { it.startEpochMs < untilMs } }
        }

    private val windowTicker: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(WINDOW_TICK_MS)
        }
    }

    fun observeDaily(locationId: String): Flow<List<DailyEntity>> = dao.observeDaily(locationId)

    /**
     * Upserts the payload into Room and prunes rows the window no longer needs:
     * hourly before (today-start − 24 h) so a just-passed local midnight keeps a
     * short tail, daily before today's local start so the 7-row window never
     * drifts into past days.
     */
    suspend fun save(location: LocationEntity, payload: OpenMeteoForecast) {
        val zone = ZoneId.of(payload.timezone)
        val now = clock.millis()

        payload.current?.let { block ->
            dao.putCurrent(
                CurrentEntity(
                    locationId = location.id,
                    temperatureC = block.temperature2m,
                    apparentC = block.apparentTemperature,
                    humidityPct = block.relativeHumidity2m,
                    windKph = block.windSpeed10m,
                    windDirectionDeg = block.windDirection10m,
                    precipMm = block.precipitation,
                    weatherCode = block.weatherCode,
                    isDay = block.isDay != 0,
                    observedAt = localEpochMs(block.time, zone),
                    updatedAt = now,
                ),
            )
        }

        payload.hourly?.let { block ->
            val rows = block.time.indices.mapNotNull { i ->
                val temperature = block.temperature2m.getOrNull(i) ?: return@mapNotNull null
                HourlyEntity(
                    locationId = location.id,
                    startEpochMs = localEpochMs(block.time[i], zone),
                    temperatureC = temperature,
                    precipMm = block.precipitation.getOrNull(i) ?: 0.0,
                    precipProbabilityPct = block.precipitationProbability.getOrNull(i) ?: 0,
                    // null code means "no value" → -1 renders as Unknown, not Clear sky
                    weatherCode = block.weatherCode.getOrNull(i) ?: -1,
                    // missing is_day values fall back to day
                    isDay = (block.isDay.getOrNull(i) ?: 1) != 0,
                )
            }
            if (rows.isNotEmpty()) dao.putHourly(rows)
        }

        payload.daily?.let { block ->
            val rows = block.time.indices.mapNotNull { i ->
                val min = block.temperature2mMin.getOrNull(i) ?: return@mapNotNull null
                val max = block.temperature2mMax.getOrNull(i) ?: return@mapNotNull null
                DailyEntity(
                    locationId = location.id,
                    dateEpochMs = localDateStartEpochMs(block.time[i], zone),
                    tempMinC = min,
                    tempMaxC = max,
                    precipMm = block.precipitationSum.getOrNull(i) ?: 0.0,
                    precipProbabilityMaxPct = block.precipitationProbabilityMax.getOrNull(i) ?: 0,
                    weatherCode = block.weatherCode.getOrNull(i) ?: -1,
                )
            }
            if (rows.isNotEmpty()) dao.putDaily(rows)
        }

        val dayStart = localDayStart(zone)
        dao.pruneHourly(location.id, beforeMs = dayStart - 24 * 3_600_000L)
        dao.pruneDaily(location.id, beforeMs = dayStart)
    }

    private fun localDayStart(zone: ZoneId): Long =
        LocalDate.now(clock.withZone(zone)).atStartOfDay(zone).toInstant().toEpochMilli()

    /** "2026-09-21T19:45" (local, no offset) → epoch ms in the location's zone. */
    private fun localEpochMs(localIso: String, zone: ZoneId): Long =
        LocalDateTime.parse(localIso).atZone(zone).toInstant().toEpochMilli()

    /** "2026-09-21" → start of that local day in the location's zone. */
    private fun localDateStartEpochMs(localDateIso: String, zone: ZoneId): Long =
        LocalDate.parse(localDateIso).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        internal const val WINDOW_TICK_MS = 30_000L
    }
}
