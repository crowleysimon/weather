package com.crowleysimon.weather.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.crowleysimon.weather.data.WeatherIcons

/** Test selector for the decorative forecast icons. */
const val WEATHER_ICON_TAG = "weather-icon"

/**
 * Meteocons forecast icon for a WMO [code] at day or night. Decorative: the
 * condition label beside it already carries the meaning, so TalkBack skips it.
 */
@Composable
fun WeatherIcon(
    code: Int,
    isDay: Boolean?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    Image(
        painter = painterResource(WeatherIcons.iconRes(code, isDay)),
        contentDescription = null,
        modifier = modifier.size(size).testTag(WEATHER_ICON_TAG),
    )
}
