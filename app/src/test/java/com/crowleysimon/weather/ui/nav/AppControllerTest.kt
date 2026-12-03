package com.crowleysimon.weather.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppControllerTest {
    @Test
    fun home_pound_cycles_location() {
        var cycled = false
        val controller = AppController(Navigator(), cycleActiveLocation = { cycled = true; true })
        assertTrue(controller.handleKey(HardwareKey.Pound))
        assertTrue(cycled)
    }

    @Test
    fun home_star_pushes_locations() {
        val nav = Navigator()
        val controller = AppController(nav, cycleActiveLocation = { true })
        assertTrue(controller.handleKey(HardwareKey.Star))
        assertEquals(Screen.Locations, nav.current)
    }

    @Test
    fun pound_on_radar_is_unhandled() {
        val nav = Navigator().apply { push(Screen.Radar) }
        val controller = AppController(nav, cycleActiveLocation = { true })
        assertFalse(controller.handleKey(HardwareKey.Pound))
    }

    @Test
    fun pound_on_settings_cycles_location() {
        val nav = Navigator().apply { push(Screen.Settings) }
        var cycled = false
        val controller = AppController(nav, cycleActiveLocation = { cycled = true; true })
        assertTrue(controller.handleKey(HardwareKey.Pound))
        assertTrue(cycled)
    }

    @Test
    fun override_wins_over_routing() {
        val nav = Navigator().apply { push(Screen.Locations) }
        val controller = AppController(nav, cycleActiveLocation = { true })
        controller.setKeyOverride(controller) { key -> key == HardwareKey.Star }
        assertTrue(controller.handleKey(HardwareKey.Star))
        assertEquals(Screen.Locations, nav.current) // override consumed it; no default push
    }

    @Test
    fun clearKeyOverride_restores_default_routing() {
        val nav = Navigator().apply { push(Screen.Locations) }
        val controller = AppController(nav, cycleActiveLocation = { true })
        controller.setKeyOverride(controller) { true }
        controller.clearKeyOverride(controller)
        // Star on Locations is unhandled by default (the screen's override owns it)
        assertFalse(controller.handleKey(HardwareKey.Star))
        assertEquals(Screen.Locations, nav.current)
    }

    @Test
    fun call_is_never_consumed_by_routing() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        assertFalse(controller.handleKey(HardwareKey.Call)) // MainActivity owns the global refresh
    }

    @Test
    fun disabled_when_ime_focused() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        controller.hardwareShortcutsEnabled = false
        assertFalse(controller.handleKey(HardwareKey.Star))
    }
}
