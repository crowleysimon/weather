package com.crowleysimon.weather.data

import com.crowleysimon.weather.R

/**
 * WMO weather interpretation codes → Meteocons flat icon resources, mirroring
 * [WmoCodes]. Day/night selects a moon variant where the set provides one
 * (Open-Meteo's `is_day`); conditions drawn without a sun use one icon at any hour.
 */
object WeatherIcons {
    fun iconRes(code: Int, isDay: Boolean?): Int = when {
        isDay == null -> R.drawable.ic_weather_not_available
        else -> when (code) {
        0 -> dayNight(isDay, R.drawable.ic_weather_clear_day, R.drawable.ic_weather_clear_night)
        1 -> dayNight(
            isDay,
            R.drawable.ic_weather_mostly_clear_day,
            R.drawable.ic_weather_mostly_clear_night,
        )
        2 -> dayNight(
            isDay,
            R.drawable.ic_weather_partly_cloudy_day,
            R.drawable.ic_weather_partly_cloudy_night,
        )
        3 -> R.drawable.ic_weather_overcast
        45, 48 -> dayNight(isDay, R.drawable.ic_weather_fog_day, R.drawable.ic_weather_fog_night)
        51, 53, 55 -> R.drawable.ic_weather_drizzle
        56, 57, 66, 67 -> R.drawable.ic_weather_sleet
        61, 63, 65 -> R.drawable.ic_weather_rain
        71, 73, 75, 77 -> R.drawable.ic_weather_snow
        80, 81, 82 -> dayNight(
            isDay,
            R.drawable.ic_weather_partly_cloudy_day_rain,
            R.drawable.ic_weather_partly_cloudy_night_rain,
        )
        85, 86 -> dayNight(
            isDay,
            R.drawable.ic_weather_partly_cloudy_day_snow,
            R.drawable.ic_weather_partly_cloudy_night_snow,
        )
        95 -> dayNight(
            isDay,
            R.drawable.ic_weather_thunderstorms_day,
            R.drawable.ic_weather_thunderstorms_night,
        )
        96, 99 -> R.drawable.ic_weather_thunderstorms_hail
        else -> R.drawable.ic_weather_not_available
    }
    }

    private fun dayNight(isDay: Boolean, day: Int, night: Int): Int = if (isDay) day else night
}
