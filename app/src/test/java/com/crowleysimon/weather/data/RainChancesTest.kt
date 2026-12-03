package com.crowleysimon.weather.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RainChancesTest {
    private val sydney = ZoneId.of("Australia/Sydney")

    /** Builds a daily row the way the repository stores one: local day start + chance. */
    private fun day(date: String, chance: Int): DailyEntity = DailyEntity(
        locationId = "loc",
        dateEpochMs = LocalDate.parse(date).atStartOfDay(sydney).toInstant().toEpochMilli(),
        tempMinC = 10.0,
        tempMaxC = 20.0,
        precipMm = 0.0,
        precipProbabilityMaxPct = chance,
        weatherCode = 3,
    )

    @Test
    fun picks_today_and_the_max_of_the_three_days_after() {
        val daily = listOf(
            day("2026-09-20", chance = 99), // yesterday: outside
            day("2026-09-21", chance = 95), // today
            day("2026-09-22", chance = 10), // tomorrow
            day("2026-09-23", chance = 40),
            day("2026-09-24", chance = 90), // day +3: the last included
            day("2026-09-25", chance = 99), // day +4: outside
        )

        val projection = RainChances.todayAndNext3Days(
            daily = daily,
            now = Instant.parse("2026-09-21T09:45:00Z"),
            zone = sydney,
        )

        assertEquals(95, projection.todayPct)
        assertEquals(90, projection.next3DaysPct)
    }

    @Test
    fun empty_data_means_unknown_chances() {
        val projection = RainChances.todayAndNext3Days(
            daily = emptyList(),
            now = Instant.parse("2026-09-21T09:45:00Z"),
            zone = sydney,
        )

        assertNull(projection.todayPct)
        assertNull(projection.next3DaysPct)
    }

    @Test
    fun today_alone_leaves_the_three_day_chance_unknown() {
        val projection = RainChances.todayAndNext3Days(
            daily = listOf(day("2026-09-21", chance = 40)),
            now = Instant.parse("2026-09-21T09:45:00Z"),
            zone = sydney,
        )

        assertEquals(40, projection.todayPct)
        assertNull(projection.next3DaysPct)
    }

    @Test
    fun days_use_the_location_zone() {
        // 16:00 UTC is already 02:00 on the 22nd in Sydney: today is the 22nd.
        val daily = listOf(
            day("2026-09-21", chance = 50),
            day("2026-09-22", chance = 20),
            day("2026-09-23", chance = 30),
            day("2026-09-24", chance = 40),
            day("2026-09-25", chance = 60),
        )

        val projection = RainChances.todayAndNext3Days(
            daily = daily,
            now = Instant.parse("2026-09-21T16:00:00Z"),
            zone = sydney,
        )

        assertEquals(20, projection.todayPct)
        assertEquals(60, projection.next3DaysPct)
    }

    @Test
    fun dst_change_does_not_shift_the_day_window() {
        // 20:00 UTC on the 3rd is 07:00 on the 4th in Sydney — the 23-hour day
        // when daylight saving starts (02:00 AEST becomes 03:00 AEDT).
        val daily = listOf(
            day("2026-10-04", chance = 30), // today, a 23-hour local day
            day("2026-10-05", chance = 55), // tomorrow
            day("2026-10-06", chance = 20),
            day("2026-10-07", chance = 10),
        )

        val projection = RainChances.todayAndNext3Days(
            daily = daily,
            now = Instant.parse("2026-10-03T20:00:00Z"),
            zone = sydney,
        )

        assertEquals(30, projection.todayPct)
        assertEquals(55, projection.next3DaysPct)
    }
}
