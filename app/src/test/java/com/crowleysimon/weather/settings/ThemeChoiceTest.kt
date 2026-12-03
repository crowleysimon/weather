package com.crowleysimon.weather.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeChoiceTest {
    @Test
    fun system_follows_the_device_setting() {
        assertTrue(ThemeChoice.SYSTEM.isDark(systemInDark = true))
        assertFalse(ThemeChoice.SYSTEM.isDark(systemInDark = false))
    }

    @Test
    fun light_and_dark_force_their_scheme() {
        assertFalse(ThemeChoice.LIGHT.isDark(systemInDark = true))
        assertTrue(ThemeChoice.DARK.isDark(systemInDark = false))
    }
}
