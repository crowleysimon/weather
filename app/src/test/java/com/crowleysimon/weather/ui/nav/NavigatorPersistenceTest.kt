package com.crowleysimon.weather.ui.nav

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NavigatorPersistenceTest {
    @Test
    fun saveAndRestoreRoundTripsFullBackStack() {
        val original = Navigator()
        original.push(Screen.Today)
        original.push(Screen.Week)
        original.push(Screen.Radar)
        original.push(Screen.Locations)
        original.push(Screen.LocationsMore("loc-1"))
        original.push(Screen.AddLocation)
        original.push(Screen.Settings)
        original.push(Screen.About)
        original.push(Screen.Licences)
        original.push(Screen.LicenceText("mit"))

        val bundle = Bundle()
        original.saveState(bundle)

        val restored = Navigator()
        restored.restoreState(bundle)

        val expected = listOf(
            Screen.LicenceText("mit"),
            Screen.Licences,
            Screen.About,
            Screen.Settings,
            Screen.AddLocation,
            Screen.LocationsMore("loc-1"),
            Screen.Locations,
            Screen.Radar,
            Screen.Week,
            Screen.Today,
            Screen.Home,
        )
        for ((index, screen) in expected.withIndex()) {
            assertEquals(screen, restored.current)
            if (index < expected.lastIndex) {
                assertTrue(restored.pop())
            } else {
                assertFalse(restored.canGoBack)
            }
        }
    }

    @Test
    fun malformedBundleLeavesNavigatorAtHome() {
        val bad = Bundle().apply {
            putParcelableArrayList(
                "weather.nav.entries",
                arrayListOf(Bundle().apply { putString("type", "radar") }),
            )
        }
        val restored = Navigator()
        restored.restoreState(bad)

        assertEquals(Screen.Home, restored.current)
        assertFalse(restored.canGoBack)
    }
}
