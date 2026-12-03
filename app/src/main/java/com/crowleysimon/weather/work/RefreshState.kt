package com.crowleysimon.weather.work

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One shared truth for "a refresh is running / the last one failed", observed by
 * Home and driven by the Call key, the Home hint and any future surface. Spec §9
 * keeps this in memory rather than Room.
 */
@Singleton
class RefreshState @Inject constructor(
    private val refresher: ForecastRefresher,
) {
    private val refreshing = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)

    val isRefreshing: StateFlow<Boolean> = refreshing
    val refreshFailed: StateFlow<Boolean> = failed

    /** Runs a refresh unless one is already in flight; false when it failed. */
    suspend fun refreshNow(): Boolean {
        if (!refreshing.compareAndSet(false, true)) return !failed.value
        return try {
            val ok = refresher.refreshAll()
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
    suspend fun refreshLocation(locationId: String): Boolean {
        if (!refreshing.compareAndSet(false, true)) return !failed.value
        return try {
            val ok = refresher.refreshOne(locationId)
            failed.value = !ok
            ok
        } finally {
            refreshing.value = false
        }
    }
}
