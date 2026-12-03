package com.crowleysimon.weather.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.network.TileSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

val REFRESH_INTERVALS = listOf(1, 3, 6, 12)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val tiles: TileSource,
) : ViewModel() {
    val refreshIntervalHours: StateFlow<Int> = settings.refreshIntervalHours
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1)

    val hintBarStyle: StateFlow<HintBarStyle> = settings.hintBarStyle
        .stateIn(viewModelScope, SharingStarted.Eagerly, HintBarStyle.DEFAULT)

    val themeChoice: StateFlow<ThemeChoice> = settings.themeChoice
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeChoice.SYSTEM)

    val localHintBarStyle: StateFlow<HintBarStyle?> = settings.localHintBarStyle
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val localThemeChoice: StateFlow<ThemeChoice?> = settings.localThemeChoice
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val hasFamilyPreferences: StateFlow<Boolean> = settings.familyPreferences
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun adjustInterval(direction: Int) = viewModelScope.launch {
        val current = settings.refreshIntervalHours.first()
        val index = REFRESH_INTERVALS.indexOf(current).coerceAtLeast(0)
        val next = REFRESH_INTERVALS[(index + direction).mod(REFRESH_INTERVALS.size)]
        settings.setRefreshIntervalHours(next)
    }

    fun adjustHintBar(direction: Int) = viewModelScope.launch {
        if (settings.familyPreferences.first() != null) {
            val options: List<HintBarStyle?> = listOf(null) + HintBarStyle.entries
            val current = settings.localHintBarStyle.first()
            val index = options.indexOf(current).coerceAtLeast(0)
            val next = options[(index + direction).mod(options.size)]
            settings.setHintBarStyle(next)
        } else {
            val styles = HintBarStyle.entries
            val current = settings.hintBarStyle.first()
            val index = styles.indexOf(current).coerceAtLeast(0)
            val next = styles[(index + direction).mod(styles.size)]
            settings.setHintBarStyle(next)
        }
    }

    fun adjustTheme(direction: Int) = viewModelScope.launch {
        if (settings.familyPreferences.first() != null) {
            val options: List<ThemeChoice?> = listOf(null) + ThemeChoice.entries
            val current = settings.localThemeChoice.first()
            val index = options.indexOf(current).coerceAtLeast(0)
            val next = options[(index + direction).mod(options.size)]
            settings.setThemeChoice(next)
        } else {
            val choices = ThemeChoice.entries
            val current = settings.themeChoice.first()
            val index = choices.indexOf(current).coerceAtLeast(0)
            val next = choices[(index + direction).mod(choices.size)]
            settings.setThemeChoice(next)
        }
    }

    fun clearTileCache(): Job = viewModelScope.launch { tiles.clearCache() }
}
