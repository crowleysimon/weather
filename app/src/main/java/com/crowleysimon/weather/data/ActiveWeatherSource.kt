package com.crowleysimon.weather.data

import com.crowleysimon.weather.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The active location's current weather as a palette family; null means the fallback. */
@Singleton
class ActiveWeatherSource @Inject constructor(
    private val locations: LocationRepository,
    private val settings: SettingsStore,
    private val forecasts: ForecastRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val family: Flow<WeatherFamily?> =
        locations.observeActive(settings.activeLocationId).flatMapLatest { location ->
            if (location == null) {
                flowOf(null)
            } else {
                forecasts.observeCurrent(location.id)
                    .map { current -> current?.let { WeatherFamilies.familyFor(it.weatherCode) } }
            }
        }
}
