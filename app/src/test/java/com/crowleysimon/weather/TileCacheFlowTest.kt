package com.crowleysimon.weather

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.NetworkModule
import com.crowleysimon.weather.di.TestTileSourceBinding
import com.crowleysimon.weather.network.TileFetcher
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S13 + S15 in one path: OK on Settings' "Clear tile cache" reaches the graph's
 * *production* [TileFetcher] and the real disk cache directory is emptied.
 *
 * `MainActivityKeyFlowTest` counts the invocation on the graph's `FakeTileSource`, and
 * `TileFetcherTest` drives a hand-built `TileFetcher` at tier 3 — so the invocation,
 * the production fetcher and the disk effect had never been in one exercised path.
 * [TestTileSourceBinding] puts the production fetcher back on the graph; the test seeds
 * files in the production cache directory, drives the real activity's keys, and
 * asserts the filesystem.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class TileCacheFlowTest {
    init {
        // Before the Hilt component is created, at the compose rule's activity launch.
        TestTileSourceBinding.useProduction = true
    }

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    /** The graph's [TileSource]: must be the production fetcher for this row to mean anything. */
    @Inject
    lateinit var tiles: TileSource

    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        hiltRule.inject()
        assertTrue(
            "the graph must bind the production TileFetcher, was ${tiles::class.java.name}",
            tiles is TileFetcher,
        )
        cacheDir = NetworkModule.provideTileCacheDir(context)
        cacheDir.mkdirs()
        cacheDir.resolve("cached-tile-a").writeBytes("a".toByteArray())
        cacheDir.resolve("cached-tile-b").writeBytes("bb".toByteArray())
        runBlocking { locations.addSample() }
        await("1 Today")
    }

    @After
    fun tearDown() {
        TestTileSourceBinding.useProduction = false
    }

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    @Test
    fun clearing_the_tile_cache_from_settings_empties_the_real_disk_cache() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("1 Refresh interval: 1 hour")
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        await("4 Clear tile cache")
        composeRule.onNodeWithText("4 Clear tile cache").assertIsDisplayed()
        assertTrue(
            "the test must start with cached tiles on disk, otherwise it proves nothing",
            cacheDir.listFiles()!!.isNotEmpty(),
        )

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        val deadline = System.nanoTime() + 15_000_000_000L
        while (System.nanoTime() < deadline && cacheDir.listFiles()?.isNotEmpty() == true) {
            composeRule.waitForIdle()
            Thread.sleep(10)
        }
        assertEquals(
            "OK on Clear tile cache must empty the real production cache directory",
            emptyList<String>(),
            cacheDir.listFiles()?.map { it.name } ?: emptyList<String>(),
        )
    }
}
