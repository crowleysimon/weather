package com.crowleysimon.weather.work

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One shared truth for "a refresh is running / the last one failed", observed by
 * Home and driven by the Call key, the Home hint and any future surface. Spec §9
 * keeps this in memory rather than Room.
 */
@Singleton
class RefreshState @Inject constructor(
    private val refresher: ForecastRefresher,
) {
    private val locationRefreshMutex = Mutex()
    private val refreshing = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)

    val isRefreshing: StateFlow<Boolean> = refreshing
    val refreshFailed: StateFlow<Boolean> = failed

    /** Waits behind active work and returns this refresh's outcome, never an existing one's. */
    suspend fun refreshNow(): Boolean = locationRefreshMutex.withLock {
        refreshing.value = true
        try {
            val ok = refresher.refreshAll().succeeded
            failed.value = !ok
            ok
        } finally {
            refreshing.value = false
        }
    }

    /**
     * Refreshes a single location (e.g. one just added) under the same
     * single-flight guard and shared flags, so Home's existing "Refreshing…" /
     * "Update failed" status covers it without any new UI.
     */
    suspend fun refreshLocation(locationId: String): Boolean = locationRefreshMutex.withLock {
        refreshing.value = true
        try {
            val ok = refresher.refreshOne(locationId).succeeded
            failed.value = !ok
            ok
        } finally {
            refreshing.value = false
        }
    }
}
