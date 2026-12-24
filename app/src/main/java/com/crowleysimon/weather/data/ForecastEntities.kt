package com.crowleysimon.weather.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** One row per saved location, upserted on every refresh. */
@Entity(tableName = "current_conditions")
data class CurrentEntity(
    @PrimaryKey val locationId: String,
    val temperatureC: Double,
    val apparentC: Double,
    val humidityPct: Int,
    val windKph: Double,
    val windDirectionDeg: Int,
    val precipMm: Double?,
    val weatherCode: Int,
    val observedAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "1") val isDay: Boolean? = true,
)

/** Hour-start epoch millis in UTC; rendered in the location's timezone. */
@Entity(
    tableName = "hourly",
    primaryKeys = ["locationId", "startEpochMs"],
)
data class HourlyEntity(
    val locationId: String,
    val startEpochMs: Long,
    val temperatureC: Double,
    val precipMm: Double?,
    val precipProbabilityPct: Int?,
    val weatherCode: Int,
    @ColumnInfo(defaultValue = "1") val isDay: Boolean? = true,
)

/** Local-day-start epoch millis; LIMIT 7 at read time. */
@Entity(
    tableName = "daily",
    primaryKeys = ["locationId", "dateEpochMs"],
)
data class DailyEntity(
    val locationId: String,
    val dateEpochMs: Long,
    val tempMinC: Double,
    val tempMaxC: Double,
    val precipMm: Double?,
    val precipProbabilityMaxPct: Int?,
    val weatherCode: Int,
)
