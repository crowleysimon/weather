package com.crowleysimon.weather.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * The [file] exists so tests can give each test its own file (and, for the corruption
 * test, corrupt the exact file the production factory will read); production always
 * uses the default. Only one DataStore may be active for a given file at a time.
 */
internal fun createSettingsDataStore(
    context: Context,
    scope: CoroutineScope,
    file: File = context.preferencesDataStoreFile("settings"),
): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { file },
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    )
