package com.crowleysimon.weather.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WmoCodesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun every_code_resolves_to_an_existing_string() {
        for (code in 0..99) {
            val label = context.getString(WmoCodes.labelRes(code))
            assertTrue("code $code produced a blank label", label.isNotBlank())
        }
    }

    @Test
    fun unknown_codes_map_to_the_unknown_string() {
        assertEquals(R.string.wmo_unknown, WmoCodes.labelRes(42))
        assertEquals(R.string.wmo_unknown, WmoCodes.labelRes(-1))
        assertEquals("Unknown", context.getString(R.string.wmo_unknown))
    }

    @Test
    fun known_codes_map_to_their_own_strings() {
        assertEquals(R.string.wmo_0, WmoCodes.labelRes(0))
        assertEquals(R.string.wmo_3, WmoCodes.labelRes(3))
        assertEquals(R.string.wmo_51, WmoCodes.labelRes(51))
        assertEquals(R.string.wmo_99, WmoCodes.labelRes(99))
    }

    @Test
    fun rain_table_matches_spec() {
        val rain = setOf(
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99,
        )
        for (code in 0..99) {
            if (code in rain) {
                assertTrue("code $code should be rain", WmoCodes.isRain(code))
            } else {
                assertFalse("code $code should not be rain", WmoCodes.isRain(code))
            }
        }
    }
}
