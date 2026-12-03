package com.crowleysimon.weather.benchmark

import android.view.KeyEvent
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    // Startup-profile rules: only the app's entry path, so R8/D8 can lay out the
    // primary dex around what actually runs at cold start on the F25.
    @Test
    fun startupProfile() {
        rule.collect(
            packageName = "com.crowleysimon.weather",
            includeInStartupProfile = true,
        ) {
            startActivityAndWait()
        }
    }

    // Baseline-profile rules: the main-screen walk. No text waits — forecast
    // content is network-dependent, so the walk tolerates an unloaded list.
    @Test
    fun baselineProfile() {
        rule.collect(packageName = "com.crowleysimon.weather") {
            startActivityAndWait()
            device.waitForIdle()
            repeat(8) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_DOWN) }
            repeat(8) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_UP) }
            device.pressKeyCode(KeyEvent.KEYCODE_BACK)
        }
    }
}
