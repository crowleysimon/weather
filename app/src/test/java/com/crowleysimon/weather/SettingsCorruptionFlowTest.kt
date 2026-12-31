package com.crowleysimon.weather

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.TestSettingsBinding
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S19: a corrupt settings file loads defaults without a crash *and* the production
 * corruption handler replaces the corrupt data on disk.
 *
 * The file is prepared before the graph is created ([TestSettingsBinding]), so the
 * DataStore the activity starts with is the production factory reading this exact
 * file. Corrupting the per-test unique file after startup would not exercise the
 * production handler; pointing the production factory at a test file does.
 *
 * The repair assertion is the mutation-sensitive half: `SettingsStore` catches
 * `IOException` on read, so a handler-less store still *renders* defaults (data
 * corruption surfaces as an IOException), but the corrupt bytes stay on disk and the
 * next write would throw. The handler's unique, user-visible guarantee is that the
 * store is replaced with defaults and stays writable — so that is what is asserted
 * alongside the no-crash startup.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SettingsCorruptionFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val corruptedSettingsRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                corruptFile = File(
                    context.cacheDir,
                    "settings-corrupt-${UUID.randomUUID()}.preferences_pb",
                ).apply { writeBytes(CORRUPT_BYTES) }
                TestSettingsBinding.file = corruptFile
                try {
                    base.evaluate()
                } finally {
                    TestSettingsBinding.file = null
                }
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var corruptFile: File

    @Inject
    lateinit var locations: LocationRepository

    @Before
    fun setUp() {
        hiltRule.inject()
        // Home must number Settings as row 5 for the key path below.
        runBlocking { locations.addSample() }
        await("1 Today")
    }

    @After
    fun tearDown() {
        TestSettingsBinding.file = null
    }

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun a_corrupt_settings_file_loads_defaults_without_crashing_and_is_repaired() {
        // `setUp` already awaited Home after the corrupt-file startup, so the launch
        // itself is pinned; now prove the defaults came through the running activity.

        // Defaults load through the running activity's real store.
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR)
        composeRule.waitForIdle()
        await("2 Settings")
        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2)
        composeRule.waitForIdle()
        await("1 Refresh interval: 1 hour")
        composeRule.onNodeWithText("1 Refresh interval: 1 hour").assertIsDisplayed()

        // The production handler replaced the corrupt bytes with the defaults it
        // served, so the store is healthy rather than throwing on every later read.
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline && corruptFile.readBytes().contentEquals(CORRUPT_BYTES)) {
            composeRule.waitForIdle()
            Thread.sleep(10)
        }
        assertFalse(
            "the production corruption handler must replace the corrupt file with defaults",
            corruptFile.readBytes().contentEquals(CORRUPT_BYTES),
        )
    }

    private companion object {
        /**
         * Bytes the preferences proto cannot decode. A text blob can parse as a valid
         * proto with unknown fields, which would never reach the handler, so this is
         * deliberately unparseable wire data.
         */
        val CORRUPT_BYTES = ByteArray(64) { 0xFF.toByte() }
    }
}
