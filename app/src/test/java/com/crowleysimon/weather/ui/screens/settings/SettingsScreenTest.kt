package com.crowleysimon.weather.ui.screens.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.settings.SettingsScreenRobot
import com.crowleysimon.weather.testing.testSettingsStore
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
class SettingsScreenTest {
    @get:Rule
    val compose = ScreenTestHarness()

    private val screen = SettingsScreenRobot(compose)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private var clearedCount = 0
    private val fakeTiles = object : com.crowleysimon.weather.network.TileSource {
        override suspend fun fetch(url: String): ByteArray? = null
        override suspend fun clearCache() { clearedCount++ }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearedCount = 0
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun setContent(store: SettingsStore) {
        val viewModel = SettingsViewModel(settings = store, tiles = fakeTiles)
        screen.show(viewModel)
    }

    @Test
    fun renders_rows_and_defaults() {
        setContent(testSettingsStore(context, scope))
        screen.assertDefaultRows()
    }

    @Test
    fun right_on_interval_row_cycles_values_and_wraps() {
        setContent(testSettingsStore(context, scope))
        // Interval row has focus by default
        screen.cycleValueForward()
        screen.assertRefreshInterval(3)
        screen.cycleValueForward()
        screen.assertRefreshInterval(6)
        screen.cycleValueForward()
        screen.assertRefreshInterval(12)
        screen.cycleValueForward()
        screen.assertRefreshInterval(1)
        screen.cycleValueBackward()
        screen.assertRefreshInterval(12)
    }

    @Test
    fun down_to_clear_cache_row_and_ok_invokes_action() {
        setContent(testSettingsStore(context, scope))
        screen.focusClearCacheRow()
        screen.selectFocusedRow()
        assertEquals(1, clearedCount)
    }

    @Test
    fun right_on_theme_row_cycles_system_light_dark() {
        setContent(testSettingsStore(context, scope))
        screen.focusThemeRow()
        screen.cycleValueForward()
        screen.assertTheme("Light")
        screen.cycleValueForward()
        screen.assertTheme("Dark")
        screen.cycleValueForward()
        screen.assertTheme("System")
        screen.cycleValueBackward()
        screen.assertTheme("Dark")
    }

    @Test
    fun hints_follow_the_focused_row() {
        setContent(testSettingsStore(context, scope))

        // Rows 1-3 adjust a value.
        screen.assertValueHints()
        repeat(2) {
            screen.moveToNextRowAndSettle()
            screen.assertValueHints()
        }

        // Rows 4-6 open an action.
        repeat(3) {
            screen.moveToNextRowAndSettle()
            screen.assertActionHints()
        }
    }

    @Test
    fun ok_on_interval_row_advances_to_three_hours() {
        setContent(testSettingsStore(context, scope))

        // The interval row has focus by default.
        screen.selectFocusedRow()

        screen.assertRefreshInterval(3)
    }

    @Test
    fun right_on_clear_cache_row_changes_nothing() {
        val store = testSettingsStore(context, scope)
        setContent(store)
        screen.focusClearCacheRow()
        screen.waitForIdle()
        assertEquals(0, clearedCount)

        screen.cycleValueForward()
        screen.waitForIdle()

        assertEquals(0, clearedCount)
        assertEquals(1, runBlocking { store.refreshIntervalHours.first() })
        assertEquals(HintBarStyle.DEFAULT, runBlocking { store.hintBarStyle.first() })
        assertEquals(ThemeChoice.SYSTEM, runBlocking { store.themeChoice.first() })
        screen.assertActionHints()
    }
}
