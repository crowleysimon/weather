package com.crowleysimon.weather.testing.robots.locations

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.ui.screens.locations.LocationsMoreScreen
import com.crowleysimon.weather.ui.screens.locations.LocationsMoreViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme

class LocationsMoreScreenRobot(
    harness: ScreenTestHarness,
) : WeatherScreenRobot(harness) {
    fun show(locationId: String, viewModel: LocationsMoreViewModel, onClose: () -> Unit) {
        driver.setContent {
            WeatherTheme {
                ScreenHost {
                    LocationsMoreScreen(
                        locationId = locationId,
                        onClose = onClose,
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    fun assertSetAsActiveRow() = assertEventually("1 Set as active")

    fun assertDeleteRow() = assertEventually("2 Delete")

    fun assertLocationHeader() = assertEventually("Wollongong, New South Wales")

    fun assertDeleteDialog() = assertEventually("Delete location?")

    fun assertDeleteDialogNamesLocation() {
        assertEventually("Remove Wollongong, New South Wales and its forecast?")
        withCompose {
            onNodeWithText("Remove Wollongong, New South Wales and its forecast?")
                .assertIsDisplayed()
        }
    }

    fun assertHintBarHidden() {
        withCompose { this.assertHintBarHidden() }
    }

    fun focusDeleteRow() = driver.pressRoot(Key.DirectionDown)

    fun returnToDeleteRow() = driver.pressRoot(Key.DirectionDown)

    fun returnToActiveRow() = driver.pressRoot(Key.DirectionUp)

    fun selectFocusedRow() = driver.pressRoot(Key.DirectionCenter)

    fun confirmDelete() {
        withCompose { onNodeWithText("Delete").performClick() }
    }

    fun cancelDelete() {
        withCompose { onNodeWithText("Cancel").performClick() }
    }

    fun assertDeleteRowSelected() {
        selectedDeleteRow().assertIsSelected()
    }

    fun assertDeleteRowHighlightAbsent() {
        selectedDeleteRow().assertDoesNotExist()
    }

    fun assertDeleteDialogDismissed() {
        withCompose { onNodeWithText("Delete location?").assertDoesNotExist() }
    }

    fun assertDeleteRowDisplayed() {
        withCompose { onNodeWithText("2 Delete").assertIsDisplayed() }
    }

    fun awaitClosed(readClosedCount: () -> Int) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) { readClosedCount() == 1 }
    }

    fun awaitActiveLocation(id: String, readActiveLocationId: () -> String?) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            pumpRoot()
            readActiveLocationId() == id
        }
    }

    fun awaitNoLocations(readLocationsEmpty: () -> Boolean) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            pumpRoot()
            readLocationsEmpty()
        }
    }

    fun awaitNoActiveLocation(readActiveLocationId: () -> String?) {
        waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            pumpRoot()
            readActiveLocationId() == null
        }
    }

    private fun selectedDeleteRow(): SemanticsNodeInteraction = withCompose {
        onNode(
            isSelected() and hasAnyDescendant(hasText("2 Delete")),
            useUnmergedTree = true,
        )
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
