package com.crowleysimon.weather

import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.appearance.SystemBarsRobot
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

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val systemBars = SystemBarsRobot(activityRobot)

    @Inject
    lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun light_app_theme_gets_dark_status_bar_icons_on_a_dark_device() {
        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }

        systemBars.awaitLightStatusIcons()

        assertTrue("status bar icons stayed light on a light background", systemBars.lightStatusIcons())
    }

    @Test
    fun light_app_theme_gets_dark_navigation_bar_icons_on_a_dark_device() {
        runBlocking { settings.setThemeChoice(ThemeChoice.LIGHT) }

        systemBars.awaitLightNavigationIcons()

        assertTrue("navigation bar icons stayed light on a light background", systemBars.lightNavigationIcons())
    }
}
