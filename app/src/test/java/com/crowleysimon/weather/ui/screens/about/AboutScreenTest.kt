package com.crowleysimon.weather.ui.screens.about

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.robots.screens.AboutScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * AboutScreen had no test at all, so nothing caught a regression in a screen
 * every user visits to check the version. It is a read-only recipe: paragraphs
 * scroll with Up/Down and OK deliberately does nothing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AboutScreenTest {
    @get:Rule
    val compose = ScreenTestHarness()

    private val about = AboutScreenRobot(compose)

    @Test
    fun renders_the_attribution_and_weather_source_paragraphs() {
        about.show()

        // The paragraphs a user actually reads to judge the app: where the data
        // comes from, and what it is not affiliated with.
        val context = ApplicationProvider.getApplicationContext<Context>()
        about.assertParagraphsDisplayed(
            listOf(
                R.string.about_data,
                R.string.about_attribution,
                R.string.about_weather_sources,
            ).map(context::getString),
        )
    }

    @Test
    fun ok_does_nothing_because_the_screen_is_read_only() {
        var closed = false
        about.show(onClose = { closed = true })

        about.pressOk()

        // The recipe is read-only: Enter must not close the screen, or a stray
        // keypress would drop the user out of the about text.
        assertFalse("OK must not activate anything on a read-only screen", closed)
    }

    @Test
    fun hint_bar_is_hidden_when_there_are_no_non_obvious_hints() {
        about.show()
        about.assertHintBarHidden()
    }
}
