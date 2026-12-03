package com.crowleysimon.weather.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeatherIconsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun every_code_resolves_to_an_existing_drawable() {
        for (code in 0..99) {
            for (isDay in listOf(true, false)) {
                val icon = WeatherIcons.iconRes(code, isDay)
                val drawable = context.getDrawable(icon)
                assertNotNull("code $code (isDay=$isDay) has no drawable", drawable)
                assertNotEquals("code $code (isDay=$isDay) resolved to id 0", 0, icon)
            }
        }
    }

    @Test
    fun unknown_codes_map_to_not_available() {
        assertEquals(R.drawable.ic_weather_not_available, WeatherIcons.iconRes(42, true))
        assertEquals(R.drawable.ic_weather_not_available, WeatherIcons.iconRes(-1, false))
    }

    @Test
    fun known_codes_map_to_their_own_icons() {
        assertEquals(R.drawable.ic_weather_clear_day, WeatherIcons.iconRes(0, true))
        assertEquals(R.drawable.ic_weather_clear_night, WeatherIcons.iconRes(0, false))
        assertEquals(R.drawable.ic_weather_mostly_clear_day, WeatherIcons.iconRes(1, true))
        assertEquals(R.drawable.ic_weather_partly_cloudy_night, WeatherIcons.iconRes(2, false))
        assertEquals(R.drawable.ic_weather_overcast, WeatherIcons.iconRes(3, true))
        assertEquals(R.drawable.ic_weather_fog_day, WeatherIcons.iconRes(45, true))
        assertEquals(R.drawable.ic_weather_fog_night, WeatherIcons.iconRes(48, false))
        assertEquals(R.drawable.ic_weather_drizzle, WeatherIcons.iconRes(51, false))
        assertEquals(R.drawable.ic_weather_sleet, WeatherIcons.iconRes(57, true))
        assertEquals(R.drawable.ic_weather_rain, WeatherIcons.iconRes(65, false))
        assertEquals(R.drawable.ic_weather_sleet, WeatherIcons.iconRes(67, false))
        assertEquals(R.drawable.ic_weather_snow, WeatherIcons.iconRes(77, true))
        assertEquals(R.drawable.ic_weather_partly_cloudy_day_rain, WeatherIcons.iconRes(82, true))
        assertEquals(R.drawable.ic_weather_partly_cloudy_night_rain, WeatherIcons.iconRes(80, false))
        assertEquals(R.drawable.ic_weather_partly_cloudy_day_snow, WeatherIcons.iconRes(86, true))
        assertEquals(R.drawable.ic_weather_partly_cloudy_night_snow, WeatherIcons.iconRes(85, false))
        assertEquals(R.drawable.ic_weather_thunderstorms_day, WeatherIcons.iconRes(95, true))
        assertEquals(R.drawable.ic_weather_thunderstorms_night, WeatherIcons.iconRes(95, false))
        assertEquals(R.drawable.ic_weather_thunderstorms_hail, WeatherIcons.iconRes(96, true))
        assertEquals(R.drawable.ic_weather_thunderstorms_hail, WeatherIcons.iconRes(99, false))
    }

    @Test
    fun day_and_night_differ_where_variants_exist() {
        for (code in listOf(0, 1, 2, 45, 48, 80, 81, 82, 85, 86, 95)) {
            assertNotEquals(
                "code $code should have distinct day and night icons",
                WeatherIcons.iconRes(code, true),
                WeatherIcons.iconRes(code, false),
            )
        }
    }

    @Test
    fun conditions_without_day_night_variants_match() {
        for (code in listOf(3, 51, 53, 55, 56, 57, 61, 66, 67, 71, 96, 99)) {
            assertEquals(
                "code $code should map to the same icon at any hour",
                WeatherIcons.iconRes(code, true),
                WeatherIcons.iconRes(code, false),
            )
        }
    }
}
