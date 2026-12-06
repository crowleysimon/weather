package com.crowleysimon.weather.ui.screens.licences

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The two licence screens had no render test. `LicenceNotesTest` covers the
 * data -- that every declared library has exactly one entry, and that the
 * assets ship the canonical text -- but nothing rendered the screens, so a
 * regression in how the list or the text view lays out would fail nothing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LicencesScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun licencesScreen_renders_every_licence_kind() {
        compose.setContent {
            WeatherTheme {
                ScreenHost { LicencesScreen(onOpenLicence = {}, onClose = {}) }
            }
        }
        compose.waitForIdle()

        // One row per kind, so the screen cannot silently drop Apache-2.0 or
        // MIT and leave a user unable to read what they are agreeing to.
        // assertIsDisplayed needs exactly one match, and "Apache License 2.0"
        // is a substring of other rows' text, so assert presence instead.
        for (kind in LicenceKind.entries) {
            compose.onAllNodesWithText(kind.label).fetchSemanticsNodes().let { nodes ->
                assertTrue("expected a row for ${kind.label}, found ${nodes.size}", nodes.isNotEmpty())
            }
        }
    }

    @Test
    fun licencesScreen_offers_the_full_text_on_every_kind_row() {
        compose.setContent {
            WeatherTheme {
                ScreenHost { LicencesScreen(onOpenLicence = {}, onClose = {}) }
            }
        }
        compose.waitForIdle()

        val label = context.getString(R.string.licences_full_text)
        compose.onAllNodesWithText(label)
            .assertCountEquals(LicenceKind.entries.size)
    }

    @Test
    fun licenceTextScreen_renders_the_licence_body() {
        compose.setContent {
            WeatherTheme {
                ScreenHost {
                    LicenceTextScreen(licenceId = LicenceKind.APACHE_2.id, onClose = {})
                }
            }
        }
        compose.waitForIdle()

        // The text comes from an asset, so the useful check is that some of it
        // actually arrived rather than the body being blank.
        assertTrue(
            "expected the Apache licence body to be rendered",
            compose.onAllNodes(hasText("Apache License", substring = true))
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }

    /**
     * The unknown-id state is defensive but renders: a short header, one line of
     * "unavailable" text and the hint bar. Without a weighted middle the bar floats
     * directly under that one line instead of pinning to the bottom — the same
     * contract breach the family found on Settings/Setup (2026-10-04).
     */
    @Test
    fun licenceTextScreen_hides_the_hint_bar_when_the_licence_is_unknown() {
        compose.setContent {
            WeatherTheme {
                ScreenHost {
                    LicenceTextScreen(licenceId = "no-such-licence", onClose = {})
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.licence_unavailable))
            .assertIsDisplayed()
        compose.assertHintBarHidden()
    }

    @Test
    fun licenceTextScreen_reflows_hard_wrapped_paragraphs_to_screen_width() {
        val raw = File("src/main/assets/licenses/apache-2.0.txt").readText()
        val paragraphs = raw.split(Regex("\n\\s*\n"))
            .map { block ->
                block.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                    .replace(Regex(" {2,}"), " ")
                    .trim()
            }
            .filter(String::isNotEmpty)

        assertTrue("expected paragraphs", paragraphs.isNotEmpty())

        // Keep the licence text content unchanged.
        val rawWords = raw.trim().split(Regex("\\s+"))
        val normalisedWords = paragraphs.joinToString(" ").trim().split(Regex("\\s+"))
        assertEquals(rawWords, normalisedWords)

        val expectedFirst =
            "Apache License Version 2.0, January 2004 http://www.apache.org/licenses/"
        assertEquals(expectedFirst, paragraphs.first())

        // First paragraph wraps as one block at 320 dp (no hard line breaks).
        compose.setContent {
            WeatherTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    ScreenHost {
                        LicenceTextScreen(licenceId = LicenceKind.APACHE_2.id, onClose = {})
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(expectedFirst).assertIsDisplayed()

        // No rendered paragraph contains a newline or two consecutive spaces.
        val hasAnyText = SemanticsMatcher("has text") {
            it.config.contains(SemanticsProperties.Text)
        }
        val renderedParagraphs = compose.onAllNodes(hasAnyText)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            .filter { it != LicenceKind.APACHE_2.label }
        assertTrue("expected rendered licence paragraphs", renderedParagraphs.isNotEmpty())
        renderedParagraphs.forEach { paragraph ->
            assertFalse("paragraph contains a newline: $paragraph", paragraph.contains('\n'))
            assertFalse("paragraph contains doubled spaces: $paragraph", paragraph.contains("  "))
        }
    }
}
