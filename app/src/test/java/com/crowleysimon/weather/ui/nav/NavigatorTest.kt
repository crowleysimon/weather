package com.crowleysimon.weather.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test
    fun starts_on_home() {
        val navigator = Navigator()
        assertEquals(Screen.Home, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun push_and_pop() {
        val navigator = Navigator()
        navigator.push(Screen.Week)
        assertEquals(Screen.Week, navigator.current)
        assertTrue(navigator.canGoBack)
        assertTrue(navigator.pop())
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun pop_on_root_is_noop() {
        val navigator = Navigator()
        assertFalse(navigator.pop())
        assertEquals(Screen.Home, navigator.current)
    }

    @Test
    fun replaceTop_swaps_current_screen() {
        val navigator = Navigator().apply { push(Screen.Locations) }
        navigator.replaceTop(Screen.Settings)
        assertEquals(Screen.Settings, navigator.current)
        assertTrue(navigator.canGoBack)
    }

    @Test
    fun popToRoot_clears_to_home() {
        val navigator = Navigator().apply {
            push(Screen.Locations)
            push(Screen.LocationsMore("id"))
        }
        navigator.popToRoot()
        assertEquals(Screen.Home, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun saveKeys_are_stable_per_screen() {
        assertEquals("home", Screen.Home.saveKey())
        assertEquals("today", Screen.Today.saveKey())
        assertEquals("week", Screen.Week.saveKey())
        assertEquals("radar", Screen.Radar.saveKey())
        assertEquals("locations", Screen.Locations.saveKey())
        assertEquals("locations-more:abc", Screen.LocationsMore("abc").saveKey())
        assertEquals("add-location", Screen.AddLocation.saveKey())
        assertEquals("settings", Screen.Settings.saveKey())
        assertEquals("about", Screen.About.saveKey())
        assertEquals("licences", Screen.Licences.saveKey())
        assertEquals("licence-text:x", Screen.LicenceText("x").saveKey())
    }
}
