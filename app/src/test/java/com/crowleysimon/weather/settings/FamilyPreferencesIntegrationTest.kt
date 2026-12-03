package com.crowleysimon.weather.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.family.ui.prefs.FamilyPreferencesContract
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.ui.screens.settings.SettingsViewModel
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class FamilyPreferencesIntegrationTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context

    private val fakeTiles = object : TileSource {
        override suspend fun fetch(url: String): ByteArray? = null
        override suspend fun clearCache() = Unit
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FakeFamilyPrefsProvider.themeMode = "DARK"
        FakeFamilyPrefsProvider.hintBarStyle = "COMPACT"
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun newStore(): SettingsStore = SettingsStore(
        createSettingsDataStore(
            context,
            scope,
            context.preferencesDataStoreFile("family-prefs-test-${UUID.randomUUID()}"),
        ),
        context,
    )

    @Test
    fun falls_back_to_defaults_when_settings_provider_is_absent() = runBlocking {
        val store = newStore()

        assertNull(store.familyPreferences.first())
        assertEquals(ThemeChoice.SYSTEM, store.themeChoice.first())
        assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
        assertTrue(store.isThemeFollowingFamily.first())
        assertTrue(store.isHintBarFollowingFamily.first())
    }

    @Test
    fun follows_settings_provider_and_updates_live_when_notified() = runBlocking {
        Robolectric.setupContentProvider(
            FakeFamilyPrefsProvider::class.java,
            FamilyPreferencesContract.AUTHORITY,
        )
        val store = newStore()

        assertEquals(ThemeChoice.DARK, store.themeChoice.first())
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
        assertTrue(store.isThemeFollowingFamily.first())
        assertTrue(store.isHintBarFollowingFamily.first())

        FakeFamilyPrefsProvider.themeMode = "LIGHT"
        FakeFamilyPrefsProvider.hintBarStyle = "OFF"
        context.contentResolver.notifyChange(FamilyPreferencesContract.CONTENT_URI, null)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(ThemeChoice.LIGHT, store.themeChoice.first())
        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())
    }

    @Test
    fun local_override_takes_precedence_and_clearing_returns_to_family() = runBlocking {
        Robolectric.setupContentProvider(
            FakeFamilyPrefsProvider::class.java,
            FamilyPreferencesContract.AUTHORITY,
        )
        val store = newStore()

        assertEquals(ThemeChoice.DARK, store.themeChoice.first())
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())

        store.setThemeChoice(ThemeChoice.LIGHT)
        store.setHintBarStyle(HintBarStyle.OFF)
        assertFalse(store.isThemeFollowingFamily.first())
        assertFalse(store.isHintBarFollowingFamily.first())
        assertEquals(ThemeChoice.LIGHT, store.themeChoice.first())
        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())

        // Changing family prefs must not override the local choices.
        FakeFamilyPrefsProvider.themeMode = "SYSTEM"
        FakeFamilyPrefsProvider.hintBarStyle = "DEFAULT"
        context.contentResolver.notifyChange(FamilyPreferencesContract.CONTENT_URI, null)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(ThemeChoice.LIGHT, store.themeChoice.first())
        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())

        // Clearing local overrides ("Follow family") resumes following Settings.
        store.setThemeChoice(null)
        store.setHintBarStyle(null)
        assertTrue(store.isThemeFollowingFamily.first())
        assertTrue(store.isHintBarFollowingFamily.first())
        assertEquals(ThemeChoice.SYSTEM, store.themeChoice.first())
        assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
    }

    @Test
    fun viewModel_cycles_follow_family_and_local_overrides_when_provider_present() = runBlocking {
        Robolectric.setupContentProvider(
            FakeFamilyPrefsProvider::class.java,
            FamilyPreferencesContract.AUTHORITY,
        )
        val store = newStore()
        val vm = SettingsViewModel(settings = store, tiles = fakeTiles)

        withTimeout(5_000) {
            vm.hasFamilyPreferences.first { it }
        }
        assertNull(store.localThemeChoice.first())
        assertEquals(ThemeChoice.DARK, store.themeChoice.first())

        // Follow family (null) -> SYSTEM -> LIGHT -> DARK -> Follow family (null)
        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.SYSTEM, store.localThemeChoice.first())
        assertEquals(ThemeChoice.SYSTEM, store.themeChoice.first())

        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.LIGHT, store.localThemeChoice.first())

        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.DARK, store.localThemeChoice.first())

        vm.adjustTheme(1).join()
        assertNull(store.localThemeChoice.first())
        assertEquals(ThemeChoice.DARK, store.themeChoice.first())

        // Hint bar: Follow family (null) -> DEFAULT -> COMPACT -> OFF -> Follow family (null)
        vm.adjustHintBar(1).join()
        assertEquals(HintBarStyle.DEFAULT, store.localHintBarStyle.first())
        vm.adjustHintBar(-1).join()
        assertNull(store.localHintBarStyle.first())
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
    }

    class FakeFamilyPrefsProvider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cursor = MatrixCursor(FamilyPreferencesContract.PROJECTION)
            cursor.addRow(arrayOf(themeMode, hintBarStyle))
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

        companion object {
            @Volatile
            var themeMode: String = "DARK"

            @Volatile
            var hintBarStyle: String = "COMPACT"
        }
    }
}
