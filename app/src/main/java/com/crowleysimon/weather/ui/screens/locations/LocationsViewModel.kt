package com.crowleysimon.weather.ui.screens.locations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LocationsViewModel @Inject constructor(
    private val locations: LocationRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    val rows: StateFlow<List<LocationEntity>> = locations.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeId: StateFlow<String?> = locations.observeActive(settings.activeLocationId)
        .map { it?.id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setActive(id: String): Job = viewModelScope.launch { settings.setActiveLocationId(id) }

    fun delete(id: String): Job = viewModelScope.launch {
        locations.delete(id)
        if (settings.activeLocationId.first() == id) settings.setActiveLocationId(null)
    }
}
