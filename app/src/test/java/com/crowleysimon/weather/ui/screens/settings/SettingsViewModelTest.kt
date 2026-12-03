package com.crowleysimon.weather.ui.screens.settings

import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.testSettingsStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        store = testSettingsStore(ApplicationProvider.getApplicationContext(), scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val fakeTiles = object : com.crowleysimon.weather.network.TileSource {
        override suspend fun fetch(url: String): ByteArray? = null
        override suspend fun clearCache() = Unit
    }

    private fun viewModel() = SettingsViewModel(settings = store, tiles = fakeTiles)

    @Test
    fun adjustInterval_cycles_forward_and_wraps() = runBlocking {
        val vm = viewModel()
        vm.adjustInterval(1).join()
        assertEquals(3, store.refreshIntervalHours.first())
        vm.adjustInterval(1).join()
        assertEquals(6, store.refreshIntervalHours.first())
        vm.adjustInterval(1).join()
        assertEquals(12, store.refreshIntervalHours.first())
        vm.adjustInterval(1).join()
        assertEquals(1, store.refreshIntervalHours.first())
    }

    @Test
    fun adjustInterval_cycles_backwards() = runBlocking {
        val vm = viewModel()
        vm.adjustInterval(-1).join()
        assertEquals(12, store.refreshIntervalHours.first())
    }

    @Test
    fun adjustHintBar_cycles_styles_and_wraps() = runBlocking {
        val vm = viewModel()
        vm.adjustHintBar(1).join()
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
        vm.adjustHintBar(1).join()
        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())
        vm.adjustHintBar(1).join()
        assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
        vm.adjustHintBar(-1).join()
        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())
    }

    @Test
    fun adjustTheme_cycles_system_light_dark_and_wraps() = runBlocking {
        val vm = viewModel()
        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.LIGHT, store.themeChoice.first())
        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.DARK, store.themeChoice.first())
        vm.adjustTheme(1).join()
        assertEquals(ThemeChoice.SYSTEM, store.themeChoice.first())
        vm.adjustTheme(-1).join()
        assertEquals(ThemeChoice.DARK, store.themeChoice.first())
    }
}
