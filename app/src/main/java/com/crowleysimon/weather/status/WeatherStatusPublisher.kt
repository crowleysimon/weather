package com.crowleysimon.weather.status

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Keeps [WeatherStatusSnapshotStore] synchronized with the active location's forecast
 * both reactively (while the app process is running) and on-demand (after background
 * WorkManager refreshes).
 */
@Singleton
class WeatherStatusPublisher @Inject constructor(
    private val locations: LocationRepository,
    private val forecasts: ForecastRepository,
    private val settings: SettingsStore,
    private val snapshotStore: WeatherStatusSnapshotStore,
) {
    /** Computes and writes the latest snapshot for the active location right now. */
    suspend fun publishCurrent() {
        val all = locations.allActive()
        val activeId = settings.activeLocationId.first()
        val active = all.firstOrNull { it.id == activeId } ?: all.firstOrNull()
        if (active == null) {
            snapshotStore.write(null)
            return
        }
        val current = forecasts.observeCurrent(active.id).first()
        if (current == null) {
            snapshotStore.write(null)
            return
        }
        val zone = ZoneId.of(active.timezone)
        val remainingHours = forecasts.observeHourlyFromNow(active.id, zone).first()
        snapshotStore.write(WeatherStatusFormatter.format(current, remainingHours, zone))
    }

    /** Continuously publishes status snapshots whenever active location or forecast changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAndPublish(scope: CoroutineScope): Job = scope.launch {
        locations.observeActive(settings.activeLocationId)
            .flatMapLatest { location ->
                if (location == null) {
                    flowOf(null)
                } else {
                    val zone = ZoneId.of(location.timezone)
                    combine(
                        forecasts.observeCurrent(location.id),
                        forecasts.observeHourlyFromNow(location.id, zone),
                    ) { current, hours ->
                        current?.let { WeatherStatusFormatter.format(it, hours, zone) }
                    }
                }
            }
            .distinctUntilChanged()
            .collectLatest { snapshot ->
                snapshotStore.write(snapshot)
            }
    }
}
