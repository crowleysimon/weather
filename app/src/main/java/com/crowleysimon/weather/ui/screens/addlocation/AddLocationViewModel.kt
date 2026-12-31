package com.crowleysimon.weather.ui.screens.addlocation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.network.PlaceSearch
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.work.RefreshState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Coordinates are the identity Open-Meteo gives a place; names are not unique. */
data class PlaceCoordinates(val latitude: Double, val longitude: Double)

data class AddLocationUiState(
    val query: String = "",
    val results: List<GeoResult> = emptyList(),
    val searching: Boolean = false,
    val error: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val saved: Boolean = false,
    val locationCount: Int = 0,
    val savedCoordinates: Set<PlaceCoordinates> = emptySet(),
) {
    val capReached: Boolean get() = locationCount >= MAX_LOCATIONS

    fun isSaved(result: GeoResult): Boolean =
        PlaceCoordinates(result.latitude, result.longitude) in savedCoordinates

    companion object {
        const val MAX_LOCATIONS = 9
    }
}

@HiltViewModel
class AddLocationViewModel @Inject constructor(
    private val places: PlaceSearch,
    private val locations: LocationRepository,
    private val settings: SettingsStore,
    private val refreshState: RefreshState,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val results = MutableStateFlow<List<GeoResult>>(emptyList())
    private val searching = MutableStateFlow(false)
    private val error = MutableStateFlow(false)
    private val savedLocations = MutableStateFlow<List<LocationEntity>>(emptyList())
    private val saveOutcome = MutableStateFlow<SaveOutcome?>(null)

    private enum class SaveOutcome { SUCCEEDED, FAILED }
    private val queued = MutableStateFlow(false)
    private var searchJob: Job? = null

    /** Test seam: screen tests drive search without wall-clock debounce. */
    var debounceMs: Long = DEBOUNCE_MS

    init {
        viewModelScope.launch {
            locations.observeAll().collect { savedLocations.value = it }
        }
    }

    private fun baseState() = combine(
        query,
        results,
        searching,
        error,
        savedLocations,
    ) { q, r, s, e, saved ->
        AddLocationUiState(
            query = q,
            results = r,
            searching = s,
            error = e,
            locationCount = saved.size,
            savedCoordinates = saved.map { PlaceCoordinates(it.latitude, it.longitude) }.toSet(),
        )
    }

    val state: StateFlow<AddLocationUiState> = combine(
        baseState(),
        saveOutcome,
        queued,
    ) { base, outcome, ownSaveInFlight ->
        base.copy(
            saving = ownSaveInFlight,
            saved = outcome == SaveOutcome.SUCCEEDED,
            saveFailed = outcome == SaveOutcome.FAILED,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AddLocationUiState())

    fun resetSearch() {
        searchJob?.cancel()
        query.value = ""
        results.value = emptyList()
        searching.value = false
        error.value = false
        saveOutcome.value = null
    }

    /** The screen consumes completion before popping so a later visit starts fresh. */
    fun consumeSaveSuccess() {
        if (saveOutcome.value == SaveOutcome.SUCCEEDED) saveOutcome.value = null
    }

    fun onQueryChange(newQuery: String) {
        query.value = newQuery
        searchJob?.cancel()
        // The rows on screen were fetched for the previous query, and OK from the
        // field saves `results.firstOrNull()`. They are stale the moment the field
        // changes: clear them so a quick OK after a correction cannot save a place
        // the field no longer names, and let the search below repopulate the list
        // for the new query.
        results.value = emptyList()
        if (newQuery.isBlank()) {
            searching.value = false
            error.value = false
            return
        }
        // The request has not started yet, but the field already names what to look
        // for: show "Searching…" during the debounce instead of the results area's
        // "No places found", and drop the previous query's "Search failed" so it
        // cannot sit alongside the new search.
        startSearch(newQuery, immediate = false)
    }

    /**
     * Reruns the query that failed. The field still names it, so a transient
     * network error must not cost a retype: the request goes at once (there is
     * nothing left to debounce) and the screen says "Searching…" again.
     */
    fun retry() {
        if (!error.value || query.value.isBlank()) return
        startSearch(query.value, immediate = true)
    }

    private fun startSearch(target: String, immediate: Boolean) {
        searchJob?.cancel()
        searching.value = true
        error.value = false
        searchJob = viewModelScope.launch {
            if (!immediate && debounceMs > 0) delay(debounceMs)
            try {
                results.value = places.search(target.trim())
                error.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Search must never crash the screen: show the error row instead.
                error.value = true
                results.value = emptyList()
            } finally {
                // A superseded search is cancelled by the next query, which has
                // already set searching = true for itself: only the current job
                // may clear the status, or the debounce wait goes blank again.
                if (isActive) searching.value = false
            }
        }
    }

    /**
     * Saves, activates and fetches the place; the caller closes the screen. A place
     * already in the list is activated rather than inserted a second time, so it
     * cannot consume another of the nine slots.
     * The refresh runs through the shared [RefreshState] in this (activity-scoped)
     * ViewModel, so it survives the screen closing and Home shows its status.
     */
    fun save(result: GeoResult): Job = viewModelScope.launch {
        saveOutcome.value = null
        queued.value = true
        try {
            val id = locations.addOrGetExisting(result)
            settings.setActiveLocationId(id)
            saveOutcome.value = if (refreshState.refreshLocation(id)) SaveOutcome.SUCCEEDED else SaveOutcome.FAILED
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the location and the screen so a failed first fetch is explicit.
            saveOutcome.value = SaveOutcome.FAILED
        } finally {
            queued.value = false
        }
    }

    companion object {
        const val DEBOUNCE_MS = 300L
    }
}
