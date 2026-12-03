package com.crowleysimon.weather.ui.screens.settings

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.theme.WeatherTheme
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
    val composeRule = createComposeRule()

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

    /** Waits for the condition instead of asserting immediately (§13: races). */
    private fun assertEventually(vararg texts: String) {
        texts.forEach { text ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule
                    .onAllNodes(androidx.compose.ui.test.hasText(text, substring = true))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithText(text, substring = true).assertExists()
        }
    }

    private fun setContent(store: SettingsStore) {
        val viewModel = SettingsViewModel(settings = store, tiles = fakeTiles)
        composeRule.setContent {
            WeatherTheme {
                SettingsScreen(
                    onClose = {},
                    onAbout = {},
                    onLicences = {},
                    viewModel = viewModel,
                )
            }
        }
    }

    @Test
    fun renders_rows_and_defaults() {
        setContent(testSettingsStore(context, scope))
        assertEventually(
            "1 Refresh interval: 1 hour",
            "2 Hint bar: Default",
            "3 Theme: System",
            "4 Clear tile cache",
            "5 About",
            "6 Open-source licences",
        )
        composeRule.onNodeWithText("◀▶").assertExists()
        composeRule.onNodeWithText("Change").assertExists()
        composeRule.onNodeWithText("Close").assertDoesNotExist()
    }

    @Test
    fun right_on_interval_row_cycles_values_and_wraps() {
        setContent(testSettingsStore(context, scope))
        // Interval row has focus by default
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("1 Refresh interval: 3 hours")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("1 Refresh interval: 6 hours")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("1 Refresh interval: 12 hours")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("1 Refresh interval: 1 hour")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEventually("1 Refresh interval: 12 hours")
    }

    @Test
    fun down_to_clear_cache_row_and_ok_invokes_action() {
        setContent(testSettingsStore(context, scope))
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, clearedCount)
    }

    @Test
    fun right_on_theme_row_cycles_system_light_dark() {
        setContent(testSettingsStore(context, scope))
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("3 Theme: Light")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("3 Theme: Dark")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEventually("3 Theme: System")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEventually("3 Theme: Dark")
    }

    @Test
    fun hints_follow_the_focused_row() {
        setContent(testSettingsStore(context, scope))

        // Rows 1-3 adjust a value.
        assertHints(change = true)
        repeat(2) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
            assertHints(change = true)
        }

        // Rows 4-6 open an action.
        repeat(3) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
            assertHints(change = false)
        }
    }

    @Test
    fun ok_on_interval_row_advances_to_three_hours() {
        setContent(testSettingsStore(context, scope))

        // The interval row has focus by default.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEventually("1 Refresh interval: 3 hours")
    }

    @Test
    fun right_on_clear_cache_row_changes_nothing() {
        val store = testSettingsStore(context, scope)
        setContent(store)
        repeat(3) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.waitForIdle()
        assertEquals(0, clearedCount)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()

        assertEquals(0, clearedCount)
        assertEquals(1, runBlocking { store.refreshIntervalHours.first() })
        assertEquals(HintBarStyle.DEFAULT, runBlocking { store.hintBarStyle.first() })
        assertEquals(ThemeChoice.SYSTEM, runBlocking { store.themeChoice.first() })
        assertHints(change = false)
    }

    private fun assertHints(change: Boolean) {
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        if (change) {
            composeRule.onNodeWithText("◀▶").assertIsDisplayed()
            composeRule.onNodeWithText("Change").assertIsDisplayed()
        } else {
            composeRule.assertHintBarHidden()
            composeRule.onNodeWithText("Change").assertDoesNotExist()
        }
    }
}
