package com.crowleysimon.weather.testing.robots.screens

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.screens.licences.LicenceKind
import com.crowleysimon.weather.ui.screens.licences.LicenceTextScreen
import com.crowleysimon.weather.ui.screens.licences.LicencesScreen
import com.crowleysimon.weather.ui.theme.WeatherTheme
import org.junit.Assert.assertTrue

class LicencesScreensRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    fun showLicences(
        onOpenLicence: (LicenceKind) -> Unit = {},
        onClose: () -> Unit = {},
    ) {
        driver.setContent {
            WeatherTheme {
                ScreenHost { LicencesScreen(onOpenLicence = onOpenLicence, onClose = onClose) }
            }
        }
        waitForIdle()
    }

    fun showLicenceText(
        licenceId: String,
        onClose: () -> Unit = {},
        widthDp: Int? = null,
    ) {
        driver.setContent {
            WeatherTheme {
                if (widthDp == null) {
                    ScreenHost {
                        LicenceTextScreen(licenceId = licenceId, onClose = onClose)
                    }
                } else {
                    Box(modifier = Modifier.width(widthDp.dp)) {
                        ScreenHost {
                            LicenceTextScreen(licenceId = licenceId, onClose = onClose)
                        }
                    }
                }
            }
        }
        waitForIdle()
    }

    fun assertEveryLicenceKindListed() {
        withCompose {
            for (kind in LicenceKind.entries) {
                val nodes = onAllNodesWithText(kind.label).fetchSemanticsNodes()
                assertTrue("expected a row for ${kind.label}, found ${nodes.size}", nodes.isNotEmpty())
            }
        }
    }

    fun assertFullTextOffered(expectedCount: Int) {
        val label = context.getString(R.string.licences_full_text)
        withCompose {
            onAllNodesWithText(label).assertCountEquals(expectedCount)
        }
    }

    fun assertApacheLicenceBodyRendered() {
        withCompose {
            assertTrue(
                "expected the Apache licence body to be rendered",
                onAllNodes(hasText("Apache License", substring = true))
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        }
    }

    fun assertUnavailableDisplayed() {
        withCompose {
            onNodeWithText(context.getString(R.string.licence_unavailable)).assertIsDisplayed()
        }
    }

    fun assertHintBarHidden() {
        withCompose { this@withCompose.assertHintBarHidden() }
    }

    fun awaitParagraphDisplayed(expected: String) {
        withCompose {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText(expected).assertIsDisplayed()
        }
    }

    fun renderedTexts(): List<String> = withCompose {
        onAllNodes(hasText("", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
            .filter { it.isNotEmpty() }
    }
}
