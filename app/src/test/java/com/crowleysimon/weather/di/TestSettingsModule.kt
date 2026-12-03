package com.crowleysimon.weather.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.weather.settings.createSettingsDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

/**
 * Replaces the production store with the *production* factory on a uniquely named file,
 * so no preference state can leak between tests (Robolectric shares the app data
 * directory across test classes within a run) while the corruption handler under test
 * is still production's own. [TestSettingsBinding] can point the factory at one
 * specific file for a test.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SettingsModule::class])
object TestSettingsModule {
    @Provides
    @Singleton
    fun provideSettingsScope(): CoroutineScope =
        CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    @Provides
    @Singleton
    fun provideSettingsDataStore(
        @ApplicationContext context: Context,
        scope: CoroutineScope,
    ): DataStore<Preferences> =
        createSettingsDataStore(
            context = context,
            scope = scope,
            file = TestSettingsBinding.file
                ?: File(context.cacheDir, "settings-test-${UUID.randomUUID()}.preferences_pb"),
        )
}

/**
 * Which settings file the graph's DataStore reads. `file` swaps the per-test unique
 * file for one a test has prepared (e.g. corrupted before the graph is created). Set
 * it in an instance initialiser or a rule that runs before the compose rule, and
 * reset it so no other class sees it; default null is today's behaviour.
 */
object TestSettingsBinding {
    var file: File? = null
}
