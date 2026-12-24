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

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeHourlyFromNow(locationId: String, zoneId: ZoneId): Flow<List<HourlyEntity>> =
        windowTicker.flatMapLatest {
            val fromMs = clock.millis()
            val untilMs = LocalDate.now(clock.withZone(zoneId)).plusDays(1)
                .atStartOfDay(zoneId).toInstant().toEpochMilli()
            dao.observeHourly(locationId, fromMs).map { rows -> rows.filter { it.startEpochMs < untilMs } }
        }

    private val windowTicker: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(WINDOW_TICK_MS)
        }
    }

    fun observeDaily(locationId: String): Flow<List<DailyEntity>> = dao.observeDaily(locationId)

    /** Validate and map every field before the single database transaction starts. */
    suspend fun save(location: LocationEntity, payload: OpenMeteoForecast) {
        require(payload.timezone.isNotBlank()) { "Missing forecast timezone" }
        val zone = ZoneId.of(payload.timezone)
        val current = requireNotNull(payload.current) { "Missing current conditions" }
        val hourly = requireNotNull(payload.hourly) { "Missing hourly forecast" }
        val daily = payload.daily

        requireFinite(current.temperature2m, current.apparentTemperature, current.windSpeed10m)
        require(current.precipitation == null || current.precipitation.isFinite() && current.precipitation >= 0) {
            "Invalid current precipitation"
        }
        require(current.relativeHumidity2m in 0..100) { "Invalid humidity" }
        require(current.windDirection10m in 0..360) { "Invalid wind direction" }
        require(current.isDay == null || current.isDay in 0..1) { "Invalid is_day" }
        val now = clock.millis()
        val currentRow = CurrentEntity(
            locationId = location.id,
            temperatureC = current.temperature2m,
            apparentC = current.apparentTemperature,
            humidityPct = current.relativeHumidity2m,
            windKph = current.windSpeed10m,
            windDirectionDeg = current.windDirection10m,
            precipMm = current.precipitation,
            weatherCode = current.weatherCode,
            isDay = current.isDay?.let { it != 0 },
            observedAt = localEpochMs(current.time, zone),
            updatedAt = now,
        )

        require(hourly.time.isNotEmpty() && hourly.time.size <= MAX_HOURLY_ROWS) { "Invalid hourly count" }
        aligned(
            hourly.time.size,
            hourly.temperature2m,
            hourly.precipitationProbability,
            hourly.precipitation,
            hourly.weatherCode,
            hourly.isDay,
        )
        val hourlyRows = List(hourly.time.size) { i ->
            val temperature = hourly.temperature2m[i]
            val precipitation = hourly.precipitation[i]
            val probability = hourly.precipitationProbability[i]
            val isDay = hourly.isDay[i]
            requireFinite(temperature)
            require(precipitation == null || precipitation.isFinite() && precipitation >= 0) {
                "Invalid hourly precipitation"
            }
            require(probability == null || probability in 0..100) { "Invalid rain probability" }
            require(isDay == null || isDay in 0..1) { "Invalid is_day" }
            HourlyEntity(
                locationId = location.id,
                startEpochMs = localEpochMs(hourly.time[i], zone),
                temperatureC = temperature,
                precipMm = precipitation,
                precipProbabilityPct = probability,
                weatherCode = hourly.weatherCode[i] ?: -1,
                isDay = isDay?.let { it != 0 },
            )
        }

        val dailyRows = daily?.let { block ->
            require(block.time.isNotEmpty() && block.time.size <= MAX_DAILY_ROWS) { "Invalid daily count" }
            aligned(
                block.time.size,
                block.temperature2mMax,
                block.temperature2mMin,
                block.precipitationSum,
                block.precipitationProbabilityMax,
                block.weatherCode,
            )
            List(block.time.size) { i ->
                val min = block.temperature2mMin[i]
                val max = block.temperature2mMax[i]
                val precipitation = block.precipitationSum[i]
                val probability = block.precipitationProbabilityMax[i]
                requireFinite(min, max)
                require(precipitation == null || precipitation.isFinite() && precipitation >= 0) {
                    "Invalid daily precipitation"
                }
                require(probability == null || probability in 0..100) { "Invalid rain probability" }
                DailyEntity(
                    locationId = location.id,
                    dateEpochMs = localDateStartEpochMs(block.time[i], zone),
                    tempMinC = min,
                    tempMaxC = max,
                    precipMm = precipitation,
                    precipProbabilityMaxPct = probability,
                    weatherCode = block.weatherCode[i] ?: -1,
                )
            }
        }.orEmpty()

        val dayStart = localDayStart(zone)
        dao.replaceSnapshot(
            current = currentRow,
            hourly = hourlyRows,
            daily = dailyRows,
            pruneHourlyBefore = dayStart - 24 * 3_600_000L,
            pruneDailyBefore = dayStart,
            pruneHourlyFrom = hourlyRows.last().startEpochMs + 1,
        )
    }

    private fun aligned(count: Int, vararg arrays: List<Any?>) {
        require(arrays.all { it.size == count }) { "Unaligned forecast arrays" }
    }

    private fun requireFinite(vararg values: Double) {
        require(values.all { it.isFinite() }) { "Non-finite weather value" }
    }

    private fun localDayStart(zone: ZoneId): Long =
        LocalDate.now(clock.withZone(zone)).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun localEpochMs(localIso: String, zone: ZoneId): Long =
        LocalDateTime.parse(localIso).atZone(zone).toInstant().toEpochMilli()

    private fun localDateStartEpochMs(localDateIso: String, zone: ZoneId): Long =
        LocalDate.parse(localDateIso).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        internal const val WINDOW_TICK_MS = 30_000L
        internal const val MAX_HOURLY_ROWS = 168
        internal const val MAX_DAILY_ROWS = 7
    }
}
