package com.crowleysimon.weather.ui.screens.locations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LocationsMoreViewModel @Inject constructor(
    private val locations: LocationRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    /**
     * The location this screen is about.
     *
     * A property, like every other screen's, because `stateIn` *builds* a flow: calling
     * it from the composable would restart at `null` on every recomposition and leave a
     * sharing coroutine behind each time, so the header never showed the name and the
     * delete dialog read "Remove  and its forecast?". The id arrives from the navigator
     * rather than the constructor, so the screen names it once in [setTarget] and the
     * flow switches over when a *different* location is opened.
     */
    private val target = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val location: StateFlow<LocationEntity?> = target.flatMapLatest { id ->
        if (id == null) flowOf(null) else locations.observe(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setTarget(id: String) {
        target.value = id
    }

    fun setActive(id: String) {
        viewModelScope.launch { settings.setActiveLocationId(id) }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            locations.delete(id)
            if (settings.activeLocationId.first() == id) settings.setActiveLocationId(null)
        }
    }
}
