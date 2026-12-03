package com.crowleysimon.weather.ui.nav

enum class HardwareKey { Call, Star, Pound }

/**
 * Weather's hardware-key routing. Unlike podcasts there is no player: the Call key
 * is a global refresh owned by MainActivity (consume it there so the dialer never
 * opens), so routing never consumes Call.
 */
class AppController(
    private val navigator: Navigator,
    private val cycleActiveLocation: () -> Boolean,
) {
    var hardwareShortcutsEnabled: Boolean = true
    private var keyOverrideOwner: Any? = null
    private var keyOverride: ((HardwareKey) -> Boolean)? = null

    fun setKeyOverride(owner: Any, handler: (HardwareKey) -> Boolean) {
        keyOverrideOwner = owner
        keyOverride = handler
    }

    fun clearKeyOverride(owner: Any) {
        if (keyOverrideOwner === owner) {
            keyOverrideOwner = null
            keyOverride = null
        }
    }

    /**
     * The cycle-active-location action behind `#`. Home's hint tap calls this
     * directly so touch and key cannot drift apart.
     */
    fun cycleLocation(): Boolean = cycleActiveLocation()

    fun handleKey(key: HardwareKey): Boolean {
        if (!hardwareShortcutsEnabled) return false
        if (keyOverride?.invoke(key) == true) return true

        return when (val screen = navigator.current) {
            Screen.Home -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.Locations)
                    true
                }

                HardwareKey.Pound -> cycleActiveLocation()

                HardwareKey.Call -> false
            }

            Screen.Locations, is Screen.LocationsMore -> when (key) {
                HardwareKey.Pound -> cycleActiveLocation()

                else -> false
            }

            Screen.Radar -> false

            else -> when (key) {
                HardwareKey.Pound -> cycleActiveLocation()

                else -> false
            }
        }
    }
}
