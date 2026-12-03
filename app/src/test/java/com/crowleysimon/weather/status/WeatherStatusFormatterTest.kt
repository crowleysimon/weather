package com.crowleysimon.weather.status

import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.HourlyEntity
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherStatusFormatterTest {
    private val sydney: ZoneId = ZoneId.of("Australia/Sydney")

    @Test
    fun formats_temperature_and_next_rain_hour() {
        val rainAt15 = ZonedDateTime.of(2026, 11, 29, 15, 0, 0, 0, sydney)
            .toInstant()
            .toEpochMilli()

        val snapshot = WeatherStatusFormatter.format(
            temperatureC = 18.2,
            nextRainEpochMs = rainAt15,
            zoneId = sydney,
            updatedAtMs = 1_700_000_000_000L,
        )

        assertEquals("18°", snapshot.tempLabel)
        assertEquals("Rain 15:00", snapshot.nextRainLabel)
        assertEquals("18° · Rain 15:00", snapshot.text)
        assertEquals(1_700_000_000_000L, snapshot.updatedAtMs)
    }

    @Test
    fun formats_dry_conditions_without_rain_suffix() {
        val snapshot = WeatherStatusFormatter.format(
            temperatureC = 17.6,
            nextRainEpochMs = null,
            zoneId = sydney,
            updatedAtMs = 1_700_000_000_000L,
        )

        assertEquals("18°", snapshot.tempLabel)
        assertNull(snapshot.nextRainLabel)
        assertEquals("18°", snapshot.text)
    }

    @Test
    fun rounds_near_zero_and_negative_temperatures_cleanly() {
        val nearZero = WeatherStatusFormatter.format(
            temperatureC = -0.2,
            nextRainEpochMs = null,
            zoneId = sydney,
            updatedAtMs = 1L,
        )
        assertEquals("0°", nearZero.tempLabel)
        assertEquals("0°", nearZero.text)

        val freezing = WeatherStatusFormatter.format(
            temperatureC = -3.7,
            nextRainEpochMs = null,
            zoneId = sydney,
            updatedAtMs = 1L,
        )
        assertEquals("-4°", freezing.tempLabel)
    }

    @Test
    fun picks_first_hour_meeting_rain_threshold_from_entities() {
        val current = CurrentEntity(
            locationId = "loc-1",
            temperatureC = 21.4,
            apparentC = 20.0,
            humidityPct = 60,
            windKph = 12.0,
            windDirectionDeg = 180,
            precipMm = 0.0,
            weatherCode = 2,
            observedAt = 100L,
            updatedAt = 200L,
        )
        val hour14 = ZonedDateTime.of(2026, 11, 29, 14, 0, 0, 0, sydney).toInstant().toEpochMilli()
        val hour15 = ZonedDateTime.of(2026, 11, 29, 15, 0, 0, 0, sydney).toInstant().toEpochMilli()
        val hour16 = ZonedDateTime.of(2026, 11, 29, 16, 0, 0, 0, sydney).toInstant().toEpochMilli()

        val hours = listOf(
            HourlyEntity("loc-1", hour14, 21.0, 0.0, precipProbabilityPct = 20, weatherCode = 2),
            HourlyEntity("loc-1", hour15, 20.0, 0.4, precipProbabilityPct = 35, weatherCode = 61),
            HourlyEntity("loc-1", hour16, 19.0, 1.2, precipProbabilityPct = 80, weatherCode = 63),
        )

        val snapshot = WeatherStatusFormatter.format(current, hours, sydney)

        assertEquals("21°", snapshot.tempLabel)
        assertEquals("Rain 15:00", snapshot.nextRainLabel)
        assertEquals("21° · Rain 15:00", snapshot.text)
        assertEquals(200L, snapshot.updatedAtMs)
    }
}
