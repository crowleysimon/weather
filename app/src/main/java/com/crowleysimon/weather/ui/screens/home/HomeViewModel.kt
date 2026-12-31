package com.crowleysimon.weather.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.CurrentEntity
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.RainChances
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.ui.format.Formatters
import com.crowleysimon.weather.ui.format.nowTicker
import com.crowleysimon.weather.work.RefreshState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    /** True once the active-location read has answered, including with no location. */
    val locationLoaded: Boolean = false,
    /** Saved places, including ones that are not active. Drives the hint set. */
    val locationCount: Int = 0,
    /** False until the forecast reads for the active location have all answered. */
    val loaded: Boolean = false,
    val location: LocationEntity? = null,
    val current: CurrentEntity? = null,
    /** First remaining hour today with a >=30% chance of rain, when there is one. */
    val nextRainHour: HourlyEntity? = null,
    /** Next up-to-4 upcoming hours rendered in the inline hero strip. */
    val hourlyStrip: List<HourlyEntity> = emptyList(),
    /** Highest rain chance for the location's current local day; null without a row. */
    val rainTodayPct: Int? = null,
    /** Highest daily rain chance across tomorrow..day+3; null without those rows. */
    val rainNext3DaysPct: Int? = null,
    /** Minutes since the last successful update; null means "never updated". */
    val updatedMinutes: Int? = null,
    val loading: Boolean = false,
    val refreshFailed: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val locations: LocationRepository,
    private val forecasts: ForecastRepository,
    settings: SettingsStore,
    private val refreshState: RefreshState,
    private val clock: Clock,
) : ViewModel() {
    private val activeLocation: Flow<LocationEntity?> =
        locations.observeActive(settings.activeLocationId)

    private data class LocationsData(
        val location: LocationEntity?,
        val current: CurrentEntity?,
        val nextRainHour: HourlyEntity?,
        val hourlyStrip: List<HourlyEntity>,
        val daily: List<DailyEntity>,
        val forecastLoaded: Boolean,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val data: Flow<LocationsData> = activeLocation.flatMapLatest { location ->
        if (location == null) {
            flowOf(LocationsData(null, null, null, emptyList(), emptyList(), forecastLoaded = true))
        } else {
            combine(
                forecasts.observeCurrent(location.id),
                forecasts.observeHourlyFromNow(location.id, ZoneId.of(location.timezone)),
                forecasts.observeDaily(location.id),
            ) { current, hours, daily ->
                LocationsData(
                    location = location,
                    current = current,
                    nextRainHour = hours.firstOrNull { (it.precipProbabilityPct ?: 0) >= RAIN_CHANCE_THRESHOLD },
                    hourlyStrip = hours.take(4),
                    daily = daily,
                    forecastLoaded = true,
                )
            }.onStart {
                // The menu only needs the location. Publish that first so Home's
                // navigation rows are not held behind the three forecast reads.
                emit(LocationsData(location, null, null, emptyList(), emptyList(), forecastLoaded = false))
            }
        }
    }

    val state: StateFlow<HomeUiState> = combine(
        data,
        locations.observeAll(),
        refreshState.isRefreshing,
        refreshState.refreshFailed,
        nowTicker(clock::millis, TICKER_INTERVAL_MS),
    ) { locData, allLocations, isLoading, failed, now ->
        // Derived from the ticker's now, not from the daily emission, so the day
        // windows roll while the app stays open across local midnight.
        val rain = locData.location?.let { location ->
            RainChances.todayAndNext3Days(
                daily = locData.daily,
                now = Instant.ofEpochMilli(now),
                zone = ZoneId.of(location.timezone),
            )
        }
        HomeUiState(
            locationLoaded = true,
            locationCount = allLocations.size,
            loaded = locData.forecastLoaded,
            location = locData.location,
            current = locData.current,
            nextRainHour = locData.nextRainHour,
            hourlyStrip = locData.hourlyStrip,
            rainTodayPct = rain?.todayPct,
            rainNext3DaysPct = rain?.next3DaysPct,
            updatedMinutes = if (locData.current == null) {
                null
            } else {
                Formatters.minutesSince(locData.current.updatedAt, now)
            },
            loading = isLoading,
            refreshFailed = failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refresh() {
        viewModelScope.launch { refreshState.refreshNow() }
    }

    companion object {
        const val RAIN_CHANCE_THRESHOLD = 30
        const val TICKER_INTERVAL_MS = 30_000L
    }
}
