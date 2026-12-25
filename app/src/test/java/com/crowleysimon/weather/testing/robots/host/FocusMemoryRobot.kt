package com.crowleysimon.weather.testing.robots.host

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isSelected
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking

/** Focus semantics and navigation through the real screen-restoration graph. */
class FocusMemoryRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun await(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) = driver.textExists(text, substring)

    fun assertTextDisplayed(text: String) = driver.assertTextDisplayed(text)

    /** One real activity key press, then one composition idle, exactly as the flow requires. */
    fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        waitForIdle()
    }

    fun down(times: Int) = repeat(times) { press(KeyEvent.KEYCODE_DPAD_DOWN) }

    fun back() = activity.back()

    /** Reads FocusableRow's Selected semantics from the unmerged tree. */
    fun assertRowSelected(text: String, substring: Boolean = false) {
        withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(text, substring = substring)),
                useUnmergedTree = true,
            ).assertIsSelected()
        }
    }

    /** The row must exist and explicitly be unselected, rather than merely disappear. */
    fun assertRowNotSelected(text: String) {
        withCompose {
            onNode(
                isNotSelected() and hasAnyDescendant(hasText(text)),
                useUnmergedTree = true,
            ).assertIsNotSelected()
        }
    }

    fun openSettings() {
        press(KeyEvent.KEYCODE_5)
        await(SETTINGS_FIRST_ROW, substring = true)
    }

    fun openAbout() {
        openSettings()
        down(4)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    fun awaitConditionsBlockInsideList() {
        waitUntil(timeoutMillis = 5_000) { conditionsBlockStartsInsideTheList() }
    }

    /**
     * True while the current-conditions headline starts below the list's top edge.
     * boundsInRoot retains the block's position even when the list clips it.
     */
    fun conditionsBlockStartsInsideTheList(): Boolean {
        val viewport = withCompose {
            onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        }.firstOrNull() ?: return false
        val temperature = withCompose {
            onAllNodesWithText("9.7°").fetchSemanticsNodes()
        }.firstOrNull() ?: return false
        return temperature.boundsInRoot.top > viewport.boundsInRoot.top
    }

    /**
     * Four real hourly and daily rows from an early-morning pinned clock. The fixed
     * instant keeps both read-only screens' labels independent of the wall clock.
     */
    fun seedFourRowDay(
        locations: LocationRepository,
        forecastDao: ForecastDao,
        clock: MutableTestClock,
    ) {
        val midnight = LocalDate.of(2026, 9, 21)
            .atStartOfDay(ZoneId.of("Australia/Sydney"))
            .toInstant()
        clock.set(midnight.plusSeconds(300))
        val id = runBlocking { locations.allActive().single().id }
        runBlocking {
            forecastDao.deleteForecastFor(id)
            forecastDao.putHourly(
                (1..4).map { hour ->
                    HourlyEntity(
                        locationId = id,
                        startEpochMs = midnight.plusSeconds(hour * 3_600L).toEpochMilli(),
                        temperatureC = 31.0 + hour,
                        precipMm = 0.0,
                        precipProbabilityPct = 5,
                        weatherCode = 3,
                    )
                },
            )
            forecastDao.putDaily(
                (0..3).map { day ->
                    DailyEntity(
                        locationId = id,
                        dateEpochMs = midnight.plusSeconds(day * 86_400L).toEpochMilli(),
                        tempMinC = 8.0 + day,
                        tempMaxC = 20.0 + day,
                        precipMm = 0.0,
                        precipProbabilityMaxPct = 5,
                        weatherCode = 3,
                    )
                },
            )
        }
    }

    private companion object {
        const val SETTINGS_FIRST_ROW = "1 Refresh interval:"
    }
}
