package com.crowleysimon.weather.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherFamiliesTest {
    private val documented = mapOf(
        0 to WeatherFamily.CLEAR, 1 to WeatherFamily.CLEAR,
        2 to WeatherFamily.CLOUDY, 3 to WeatherFamily.CLOUDY,
        45 to WeatherFamily.FOG, 48 to WeatherFamily.FOG,
        51 to WeatherFamily.RAIN, 53 to WeatherFamily.RAIN, 55 to WeatherFamily.RAIN,
        56 to WeatherFamily.RAIN, 57 to WeatherFamily.RAIN,
        61 to WeatherFamily.RAIN, 63 to WeatherFamily.RAIN, 65 to WeatherFamily.RAIN,
        66 to WeatherFamily.RAIN, 67 to WeatherFamily.RAIN,
        80 to WeatherFamily.RAIN, 81 to WeatherFamily.RAIN, 82 to WeatherFamily.RAIN,
        71 to WeatherFamily.SNOW, 73 to WeatherFamily.SNOW, 75 to WeatherFamily.SNOW,
        77 to WeatherFamily.SNOW, 85 to WeatherFamily.SNOW, 86 to WeatherFamily.SNOW,
        95 to WeatherFamily.STORM, 96 to WeatherFamily.STORM, 99 to WeatherFamily.STORM,
    )

    @Test
    fun every_code_maps_to_the_documented_family_or_null() {
        for (code in 0..99) {
            assertEquals("code $code", documented[code], WeatherFamilies.familyFor(code))
        }
        assertNull(WeatherFamilies.familyFor(-1))
    }

    @Test
    fun all_six_families_are_reachable() {
        val reachable = (0..99).mapNotNull { WeatherFamilies.familyFor(it) }.toSet()
        assertEquals(WeatherFamily.entries.toSet(), reachable)
    }
}
