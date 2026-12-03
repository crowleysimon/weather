package com.crowleysimon.weather.data

/** Weather families for the adaptive accent palettes; null falls back to indigo. */
enum class WeatherFamily { CLEAR, CLOUDY, FOG, RAIN, SNOW, STORM }

object WeatherFamilies {
    fun familyFor(code: Int): WeatherFamily? = when (code) {
        0, 1 -> WeatherFamily.CLEAR
        2, 3 -> WeatherFamily.CLOUDY
        45, 48 -> WeatherFamily.FOG
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> WeatherFamily.RAIN
        71, 73, 75, 77, 85, 86 -> WeatherFamily.SNOW
        95, 96, 99 -> WeatherFamily.STORM
        else -> null
    }
}
