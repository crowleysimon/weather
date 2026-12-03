package com.crowleysimon.weather.ui.screens.week

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class WeekUiState(
    val location: LocationEntity? = null,
    val days: List<DailyEntity> = emptyList(),
    /** Start of the location's current local day; null until a location is known. */
    val todayStartMs: Long? = null,
)

@HiltViewModel
class WeekViewModel @Inject constructor(
    locations: LocationRepository,
    settings: SettingsStore,
    private val forecasts: ForecastRepository,
    private val clock: Clock,
) : ViewModel() {
    private companion object {
        const val DAY_TICK_MS = 60_000L
    }

    private val activeLocation: Flow<LocationEntity?> =
        locations.observeActive(settings.activeLocationId)

    /**
     * Re-derives "today" on every tick rather than capturing it when the
     * location arrives, so a screen left open across local midnight still
     * highlights the right row. Same shape as
     * ForecastRepository.observeHourlyFromNow.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<WeekUiState> = activeLocation.flatMapLatest { location ->
        if (location == null) {
            flowOf(WeekUiState())
        } else {
            val zone = ZoneId.of(location.timezone)
            dayTicker.flatMapLatest {
                val todayStart = LocalDate.now(clock.withZone(zone))
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()
                forecasts.observeDaily(location.id)
                    .map { days ->
                        WeekUiState(
                            location,
                            days.filter { it.dateEpochMs >= todayStart },
                            todayStart,
                        )
                    }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekUiState())

    private val dayTicker: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(DAY_TICK_MS)
        }
    }
}
