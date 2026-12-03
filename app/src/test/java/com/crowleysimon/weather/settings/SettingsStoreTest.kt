package com.crowleysimon.weather.settings

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun newStore(name: String = "settings-test-${UUID.randomUUID()}"): SettingsStore =
        SettingsStore(createSettingsDataStore(context, scope, context.preferencesDataStoreFile(name)))

    @Test
    fun `defaults match the spec`() = runTest {
        val store = newStore()
        assertNull(store.activeLocationId.first())
        assertEquals(1, store.refreshIntervalHours.first())
        assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
        assertEquals(ThemeChoice.SYSTEM, store.themeChoice.first())
    }

    @Test
    fun `setters round-trip`() = runTest {
        val store = newStore()
        store.setActiveLocationId("loc-1")
        store.setRefreshIntervalHours(6)
        store.setHintBarStyle(HintBarStyle.COMPACT)
        store.setThemeChoice(ThemeChoice.DARK)
        assertEquals("loc-1", store.activeLocationId.first())
        assertEquals(6, store.refreshIntervalHours.first())
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
        assertEquals(ThemeChoice.DARK, store.themeChoice.first())
        store.setActiveLocationId(null)
        assertNull(store.activeLocationId.first())
    }
}
