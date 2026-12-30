package com.crowleysimon.weather.ui.screens.about

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.ui.theme.WeatherTheme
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
    val compose = createComposeRule()

    private fun setContent(onClose: () -> Unit = {}) {
        compose.setContent {
            WeatherTheme {
                ScreenHost { AboutScreen(onClose = onClose) }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun renders_the_attribution_and_weather_source_paragraphs() {
        setContent()

        // The paragraphs a user actually reads to judge the app: where the data
        // comes from, and what it is not affiliated with.
        val context = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        listOf(
            R.string.about_data,
            R.string.about_attribution,
            R.string.about_weather_sources,
        ).forEach { id ->
            compose.onNodeWithText(context.getString(id)).assertIsDisplayed()
        }
    }

    @Test
    fun ok_does_nothing_because_the_screen_is_read_only() {
        var closed = false
        setContent(onClose = { closed = true })

        compose.onRoot().performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()

        // The recipe is read-only: Enter must not close the screen, or a stray
        // keypress would drop the user out of the about text.
        assertFalse("OK must not activate anything on a read-only screen", closed)
    }

    @Test
    fun hint_bar_is_hidden_when_there_are_no_non_obvious_hints() {
        setContent()
        compose.assertHintBarHidden()
    }
}
