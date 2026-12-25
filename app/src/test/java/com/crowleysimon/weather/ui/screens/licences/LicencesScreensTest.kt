package com.crowleysimon.weather.ui.screens.licences

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.screens.LicencesScreensRobot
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
    val compose = ScreenTestHarness()

    private val licences = LicencesScreensRobot(compose)

    @Test
    fun licencesScreen_renders_every_licence_kind() {
        licences.showLicences()

        // One row per kind, so the screen cannot silently drop Apache-2.0 or
        // MIT and leave a user unable to read what they are agreeing to.
        // assertIsDisplayed needs exactly one match, and "Apache License 2.0"
        // is a substring of other rows' text, so assert presence instead.
        licences.assertEveryLicenceKindListed()
    }

    @Test
    fun licencesScreen_offers_the_full_text_on_every_kind_row() {
        licences.showLicences()

        licences.assertFullTextOffered(LicenceKind.entries.size)
    }

    @Test
    fun licenceTextScreen_renders_the_licence_body() {
        licences.showLicenceText(licenceId = LicenceKind.APACHE_2.id)

        // The text comes from an asset, so the useful check is that some of it
        // actually arrived rather than the body being blank.
        licences.assertApacheLicenceBodyRendered()
    }

    /**
     * The unknown-id state is defensive but renders: a short header, one line of
     * "unavailable" text and the hint bar. Without a weighted middle the bar floats
     * directly under that one line instead of pinning to the bottom — the same
     * contract breach the family found on Settings/Setup (2026-10-04).
     */
    @Test
    fun licenceTextScreen_hides_the_hint_bar_when_the_licence_is_unknown() {
        licences.showLicenceText(licenceId = "no-such-licence")

        licences.assertUnavailableDisplayed()
        licences.assertHintBarHidden()
    }

    @Test
    fun licenceTextScreen_reflows_hard_wrapped_paragraphs_to_screen_width() {
        val raw = File("src/main/assets/licenses/apache-2.0.txt").readText()
        val normalised = normaliseLicenceText(raw)

        // No normalised paragraph contains a newline or two consecutive spaces.
        assertTrue("expected paragraphs", normalised.isNotEmpty())
        normalised.forEach { paragraph ->
            assertFalse("paragraph contains a newline: $paragraph", paragraph.contains('\n'))
            assertFalse("paragraph contains doubled spaces: $paragraph", paragraph.contains("  "))
        }

        // Keep the licence text content unchanged.
        val rawWords = raw.trim().split(Regex("\\s+"))
        val normalisedWords = normalised.joinToString(" ").trim().split(Regex("\\s+"))
        assertEquals(rawWords, normalisedWords)

        val expectedFirst =
            "Apache License Version 2.0, January 2004 http://www.apache.org/licenses/"
        assertEquals(expectedFirst, normalised.first())

        // Render at 320 dp and verify every rendered paragraph has no hard line breaks
        // or doubled spaces.
        licences.showLicenceText(licenceId = LicenceKind.APACHE_2.id, widthDp = 320)
        licences.awaitParagraphDisplayed(expectedFirst)

        val renderedTexts = licences.renderedTexts()
        assertTrue("expected rendered licence paragraphs", renderedTexts.size >= 2)
        renderedTexts.forEach { text ->
            assertFalse("rendered text contains a newline: $text", text.contains('\n'))
            assertFalse("rendered text contains doubled spaces: $text", text.contains("  "))
        }
    }
}
