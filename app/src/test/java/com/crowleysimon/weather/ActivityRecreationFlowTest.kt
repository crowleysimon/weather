package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.testing.saveSampleAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end tests for [MainActivity] configuration change / process-recreation
 * behaviour: `Navigator.saveState`/`restoreState` with parameterized routes
 * (`LocationsMore(locationId)`, `LicenceText(licenceId)`), full back-stack unwinding,
 * and hardware-key continuity after `scenario.recreate()`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ActivityRecreationFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var clock: MutableTestClock

    @Before
    fun setUp() {
        hiltRule.inject()
        clock.set(SAMPLE_SEED_INSTANT)
        runBlocking {
            val wollongongId = locations.addSample()
            forecasts.saveSample(locations.get(wollongongId)!!, clock)
            val canberraId = locations.addCanberra()
            forecasts.saveSampleAt(locations.get(canberraId)!!, 21.3, clock)
            settings.setActiveLocationId(wollongongId)
        }
        await("9.7°")
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 15_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun locations_more_route_and_full_back_stack_survive_recreation_and_keep_keys_working() {
        // Home -> Locations -> LocationsMore(canberraId) via hardware keys.
        press(KeyEvent.KEYCODE_STAR)
        await("2 Canberra, Australian Capital Territory")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")
        await("Canberra, Australian Capital Territory", substring = true)

        composeRule.activityRule.scenario.recreate()

        // The parameterized LocationsMore(canberraId) screen must survive recreation
        // with its exact target location loaded.
        await("1 Set as active")
        await("Canberra, Australian Capital Territory", substring = true)
        composeRule.onNodeWithText("2 Delete").assertIsDisplayed()

        // Back unwinds LocationsMore -> Locations -> Home.
        back()
        await("1 Wollongong, New South Wales · Active")
        composeRule.onNodeWithText("2 Canberra, Australian Capital Territory").assertIsDisplayed()

        back()
        await("1 Today")
        composeRule.onNodeWithText("9.7°").assertIsDisplayed()

        // Hardware-key routing must remain wired after recreation.
        press(KeyEvent.KEYCODE_POUND)
        await("21.3°")
        composeRule.onNodeWithText("21.3°").assertIsDisplayed()
    }

    @Test
    fun four_level_settings_to_licence_text_stack_survives_recreation_and_unwinds() {
        // Home -> Settings -> Licences -> LicenceText(mit)
        press(KeyEvent.KEYCODE_5)
        await("Refresh interval:", substring = true)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted, free of charge", substring = true)

        composeRule.activityRule.scenario.recreate()

        // LicenceText(mit) must still be on top with its bundled text loaded.
        await("Permission is hereby granted, free of charge", substring = true)

        // Unwind all three levels back to Home.
        back()
        await("MIT License")
        back()
        await("Refresh interval:", substring = true)
        back()
        await("1 Today")
        composeRule.onNodeWithText("9.7°").assertIsDisplayed()
    }

    @Test
    fun cycled_active_location_on_today_survives_recreation_and_returns_home_on_that_location() {
        // Cycle Home to Canberra, then open Today.
        press(KeyEvent.KEYCODE_POUND)
        await("21.3°")
        press(KeyEvent.KEYCODE_1)
        await("21.3° · Light drizzle", substring = true)
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()

        // Today must remain on top showing Canberra's hourly rows.
        await("21.3° · Light drizzle", substring = true)
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()

        // Back returns to Home still displaying Canberra.
        back()
        await("1 Today")
        await("21.3°")
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()
    }
}
