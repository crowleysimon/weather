package com.crowleysimon.weather.testing

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.createSettingsDataStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

/** A [SettingsStore] on a uniquely named file, isolated from every other test. */
fun testSettingsStore(context: Context, scope: CoroutineScope): SettingsStore =
    SettingsStore(
        createSettingsDataStore(
            context,
            scope,
            context.preferencesDataStoreFile("settings-test-${UUID.randomUUID()}"),
        ),
    )
