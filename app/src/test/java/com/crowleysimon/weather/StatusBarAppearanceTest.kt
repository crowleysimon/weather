package com.crowleysimon.weather

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The device can be in dark mode while the app's theme choice forces light;
 * the status bar icons must follow the app (the surface they sit on), not the
 * device uiMode.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "+night")
class StatusBarAppearanceTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun light_app_theme_gets_dark_status_bar_icons_on_a_dark_device() {
        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }

        composeRule.waitUntil(timeoutMillis = 5_000) { lightStatusIcons() }

        assertTrue("status bar icons stayed light on a light background", lightStatusIcons())
    }

    @Test
    fun light_app_theme_gets_dark_navigation_bar_icons_on_a_dark_device() {
        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }

        composeRule.waitUntil(timeoutMillis = 5_000) { lightNavigationIcons() }

        assertTrue("navigation bar icons stayed light on a light background", lightNavigationIcons())
    }

    private fun lightStatusIcons(): Boolean {
        val activity = composeRule.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightStatusBars
    }

    private fun lightNavigationIcons(): Boolean {
        val activity = composeRule.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightNavigationBars
    }
}
