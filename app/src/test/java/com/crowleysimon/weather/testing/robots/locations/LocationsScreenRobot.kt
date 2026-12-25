package com.crowleysimon.weather.testing.robots.locations

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
import com.crowleysimon.weather.ui.screens.locations.LocationsScreen
import com.crowleysimon.weather.ui.screens.locations.LocationsViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme

class LocationsScreenRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    fun show(viewModel: LocationsViewModel, navigator: Navigator, controller: AppController) {
        driver.setContent {
            WeatherTheme {
                ScreenHost {
                    LocationsScreen(
                        navigator = navigator,
                        controller = controller,
                        onAdd = { navigator.push(Screen.AddLocation) },
                        onClose = {},
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    fun assertLocationRow(text: String) = assertEventually(text)

    fun assertAddLocationRow() = assertEventually("Add location")

    fun assertEmptyStateAbsent() {
        withCompose { onAllNodesWithText("No saved locations").assertCountEquals(0) }
    }

    fun assertMoreHintExists() {
        withCompose { onNodeWithText("More").assertExists() }
    }

    fun assertMoreHintAbsent() {
        withCompose { onAllNodesWithText("More").assertCountEquals(0) }
    }

    fun assertCloseHintAbsent() {
        withCompose { onNodeWithText("Close").assertDoesNotExist() }
    }

    fun assertMoreHintPinned() {
        withCompose { assertHintBarPinned("More") }
    }

    fun assertHintBarHidden() {
        withCompose { this.assertHintBarHidden() }
    }

    fun moveDown() = driver.pressRoot(Key.DirectionDown)

    fun moveUp() = driver.pressRoot(Key.DirectionUp)

    fun selectFocusedRow() = driver.pressRoot(Key.DirectionCenter)

    fun clickLocationRow(text: String) {
        withCompose { onNodeWithText(text).performClick() }
    }

    fun clickMoreHint() {
        withCompose { onNodeWithText("More").performClick() }
    }

    fun awaitActiveLocation(id: String, readActiveLocationId: () -> String?) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            pumpRoot()
            readActiveLocationId() == id
        }
    }

    fun assertActiveMarkerOnlyOnFirstRow() {
        withCompose {
            onAllNodesWithText("2 Canberra, Australian Capital Territory · Active")
                .assertCountEquals(0)
        }
    }

    fun assertLocationAbsent(text: String) {
        withCompose { onAllNodesWithText(text, substring = true).assertCountEquals(0) }
    }

    private fun assertEventually(text: String) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            withCompose {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        withCompose { onNodeWithText(text, substring = true).assertExists() }
    }

    private fun pumpRoot() {
        withCompose { onRoot().assertExists() }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
