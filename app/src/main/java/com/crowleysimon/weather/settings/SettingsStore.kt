package com.crowleysimon.weather.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.crowleysimon.family.ui.prefs.FamilyPreferences
import com.crowleysimon.family.ui.prefs.FamilyPreferencesClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@Singleton
class SettingsStore private constructor(
    private val dataStore: DataStore<Preferences>,
    private val familyPreferencesFlow: Flow<FamilyPreferences?>,
) {
    @Inject
    constructor(
        dataStore: DataStore<Preferences>,
        @ApplicationContext context: Context,
    ) : this(dataStore, FamilyPreferencesClient.observe(context))

    /** Convenience constructor for unit tests without a live FamilyPreferences provider. */
    constructor(
        dataStore: DataStore<Preferences>,
    ) : this(dataStore, flowOf(null))

    val activeLocationId: Flow<String?> = safeData().map { it[KEY_ACTIVE_LOCATION] }

    val refreshIntervalHours: Flow<Int> = safeData().map { it[KEY_REFRESH_INTERVAL] ?: 1 }

    /** Live shared family preferences from Settings, or null if Settings is unavailable. */
    val familyPreferences: Flow<FamilyPreferences?> = familyPreferencesFlow

    /** Locally persisted hint-bar override, or null when following the family default. */
    val localHintBarStyle: Flow<HintBarStyle?> = safeData().map { preferences ->
        preferences[KEY_HINT_BAR_STYLE]
            ?.let { stored -> HintBarStyle.entries.firstOrNull { it.name == stored } }
    }

    /** Locally persisted theme override, or null when following the family default. */
    val localThemeChoice: Flow<ThemeChoice?> = safeData().map { preferences ->
        preferences[KEY_THEME_CHOICE]
            ?.let { stored -> ThemeChoice.entries.firstOrNull { it.name == stored } }
    }

    /** True when no local hint-bar override is saved and the app follows the family default. */
    val isHintBarFollowingFamily: Flow<Boolean> = localHintBarStyle.map { it == null }

    /** True when no local theme override is saved and the app follows the family default. */
    val isThemeFollowingFamily: Flow<Boolean> = localThemeChoice.map { it == null }

    /** Effective hint bar style: local override -> family default -> [HintBarStyle.DEFAULT]. */
    val hintBarStyle: Flow<HintBarStyle> = combine(
        localHintBarStyle,
        familyPreferencesFlow,
    ) { local, family ->
        local ?: family?.hintBarStyle?.toLocal() ?: HintBarStyle.DEFAULT
    }.distinctUntilChanged()

    /** Effective theme choice: local override -> family default -> [ThemeChoice.SYSTEM]. */
    val themeChoice: Flow<ThemeChoice> = combine(
        localThemeChoice,
        familyPreferencesFlow,
    ) { local, family ->
        local ?: family?.themeMode?.toLocal() ?: ThemeChoice.SYSTEM
    }.distinctUntilChanged()

    suspend fun setActiveLocationId(id: String?) = edit { prefs ->
        if (id == null) prefs.remove(KEY_ACTIVE_LOCATION) else prefs[KEY_ACTIVE_LOCATION] = id
    }

    suspend fun setRefreshIntervalHours(hours: Int) = edit { it[KEY_REFRESH_INTERVAL] = hours }

    /** Persists a local hint-bar override, or clears it when [style] is null (Follow family). */
    suspend fun setHintBarStyle(style: HintBarStyle?) = edit { prefs ->
        if (style == null) {
            prefs.remove(KEY_HINT_BAR_STYLE)
        } else {
            prefs[KEY_HINT_BAR_STYLE] = style.name
        }
    }

    /** Persists a local theme override, or clears it when [choice] is null (Follow family). */
    suspend fun setThemeChoice(choice: ThemeChoice?) = edit { prefs ->
        if (choice == null) {
            prefs.remove(KEY_THEME_CHOICE)
        } else {
            prefs[KEY_THEME_CHOICE] = choice.name
        }
    }

    private fun safeData(): Flow<Preferences> = dataStore.data.catch { throwable ->
        if (throwable is IOException) emit(emptyPreferences()) else throw throwable
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }

    companion object {
        private val KEY_ACTIVE_LOCATION = stringPreferencesKey("activeLocationId")
        private val KEY_REFRESH_INTERVAL = intPreferencesKey("refreshIntervalHours")
        private val KEY_HINT_BAR_STYLE = stringPreferencesKey("hintBarStyle")
        private val KEY_THEME_CHOICE = stringPreferencesKey("themeChoice")
    }
}
