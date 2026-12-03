package com.crowleysimon.weather.ui.screens.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class TodayUiState(
    val location: LocationEntity? = null,
    val hours: List<HourlyEntity> = emptyList(),
)

@HiltViewModel
class TodayViewModel @Inject constructor(
    locations: LocationRepository,
    settings: SettingsStore,
    private val forecasts: ForecastRepository,
) : ViewModel() {
    private val activeLocation: Flow<LocationEntity?> =
        locations.observeActive(settings.activeLocationId)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<TodayUiState> = activeLocation.flatMapLatest { location ->
        if (location == null) {
            flowOf(TodayUiState())
        } else {
            // The zone comes from the location entity, never the device (Review Focus #1/#2).
            forecasts.observeHourlyFromNow(location.id, ZoneId.of(location.timezone))
                .map { hours -> TodayUiState(location = location, hours = hours) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())
}
