package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.RadarRules
import com.crowleysimon.weather.network.RadarFrame
import com.crowleysimon.weather.network.RadarMaps
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.FakeTileSource
import com.crowleysimon.weather.testing.TestRadarSource
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.holdKey
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.ui.screens.radar.RadarViewModel
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Radar, on the real graph and through the real key path.
 *
 * `RadarScreenTest` and `RadarViewModelTest` cover the screen and the ViewModel well,
 * but both construct the ViewModel themselves and drive it with `performKeyInput`,
 * which sends `repeatCount = 0` on every event and cannot express a held key. So two
 * things were untested for the one screen whose *whole* interface is the D-pad:
 *
 *  - the real `hiltViewModel()` wiring, with the real `RadarViewModel` assembled by
 *    Hilt from the real repositories and the real settings, reached by digit 3 from
 *    Home rather than by a constructed navigator.
 *  - the screen's own `onPreviewKeyEvent`, including the `isInitialPress` guard on
 *    OK. The canvas owns the viewport here (sanctioned Up/Down reuse, guidelines §1),
 *    so the key handling lives on the screen root and not on a list — a path no
 *    `DpadList`-based test touches.
 *
 * The tile *bytes* are faked (there is no tile server in the JVM harness) but the
 * URLs are the production ones, so the zoom assertions are about real tile
 * coordinates at real zoom levels, not about a counter.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RadarFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var radar: TestRadarSource

    @Inject
    lateinit var tiles: FakeTileSource

    @Inject
    lateinit var settings: SettingsStore

    private val homeFirstRow = "1 Today"
    private val attribution = "© OpenStreetMap"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        // Three frames an hour apart, on fixed epochs, so the rendered frame time is a
        // constant the assertions can name: 01:40, 02:40 and 03:40 in the location's
        // own zone, which is the timezone the screen must use rather than the
        // device's. The tiles are the smallest legal PNG; the radar layer only needs
        // bytes that decode.
        radar.maps = RadarMaps(
            host = "tilecache.rainviewer.com",
            pastFrames = listOf(
                RadarFrame(timeSec = 1_757_000_400L, path = "v2/radar/1"),
                RadarFrame(timeSec = 1_757_004_000L, path = "v2/radar/2"),
                RadarFrame(timeSec = 1_757_007_600L, path = "v2/radar/3"),
            ),
        )
        tiles.payload = TINY_PNG
        await(homeFirstRow)
    }

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    /**
     * A bounded settle for a *negative* assertion — deliberately a fixed settle, not a
     * condition-based poll.
     *
     * Cycling the active location is launched into the activity's scope and crosses
     * Room and DataStore, both of which finish on their own background dispatchers; a
     * single `waitForIdle` returns before the write has come back to the main looper,
     * so "the location did not change" would pass even while a cycle was in flight.
     * There is no predicate to poll: the assertion is that the change never happens.
     * §13's Pitfall catalogue (Testing) permits exactly this — "negative assertions
     * ('nothing was queued') have no condition to wait for; a short settle is
     * acceptable there because they can only false-pass, not false-fail." §6's
     * "Testing playbook" prohibition ("never a fixed settle. The prohibition is on
     * sleeping a fixed interval and then asserting") is about a settle before a
     * *positive* assertion, which is why this negative one is a deliberate, documented
     * exception rather than an oversight. The bound is what makes the negative
     * falsifiable (the mutation proof catches a cycling bug a single `waitForIdle`
     * missed).
     */
    private fun settle() {
        repeat(10) {
            composeRule.waitForIdle()
            Thread.sleep(5)
        }
    }

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    /** Digit 3 is Home's Radar row; the screen takes focus itself. */
    private fun openRadar() {
        press(KeyEvent.KEYCODE_3)
    }

    private fun radarTileUrls(): List<String> = tiles.fetchedUrls.filter { "rainviewer" in it }

    /** Deletes every saved place through the repository the app reads. */
    private fun removeAllLocations() {
        runBlocking {
            locations.observeAll().first().forEach { locations.delete(it.id) }
            locations.observeAll().first { it.isEmpty() }
        }
    }

    private fun loadingChips() =
        composeRule.onAllNodesWithContentDescription("Loading radar…").fetchSemanticsNodes()

    /** Pauses the loop with OK so a frame-time assertion has a stable frame to name. */
    private fun pauseTheLoop() {
        await("Pause")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Play")
    }

    /** The frame time currently on screen, read from the header (unique per frame). */
    private fun currentFrameTime(): String = SEEDED_FRAMES.single { time ->
        matches("Wollongong · $time", substring = true)
    }

    private fun nextSeededFrame(time: String): String =
        SEEDED_FRAMES[(SEEDED_FRAMES.indexOf(time) + 1) % SEEDED_FRAMES.size]

    /** Nodes whose text contains the time: the chip (exact) and the header. */
    private fun timeNodes(text: String): Int =
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    // ------------------------------------------------------------------ tests

    /**
     * The ready state, assembled by the real graph: metadata from the radar source,
     * tiles from the tile source, and the screen showing the location, the frame time
     * in the *location's* timezone and the attribution it is required to carry.
     */
    @Test
    fun the_real_graph_reaches_the_radar_ready_state_and_names_the_frame() {
        openRadar()

        await(attribution, substring = true)
        composeRule.onNodeWithText(attribution, substring = true).assertIsDisplayed()
        // The header carries "Wollongong · <frame time>"; the frame time is the
        // newest frame's own epoch rendered in the location's zone, so it is a
        // fixed string here.
        await("Wollongong · 3:40 am", substring = true)
        // It opens playing, so the OK hint offers the opposite action.
        await("Pause")
    }

    /** The metadata really was requested for the active location, once, at open. */
    @Test
    fun opening_radar_asks_the_radar_source_once() {
        openRadar()
        await(attribution, substring = true)

        assertEquals(1, radar.calls)
    }

    /**
     * The loop is the screen's headline behaviour: it opens playing on the newest
     * frame, and after the 500 ms frame interval the next frame arrives with **no
     * key press in between**. The proof is the frame's own time in the header: 3:40
     * is the frame it opens on, and 1:40 — the wrap to the oldest frame — can only
     * appear if the ticker advanced it.
     */
    @Test
    fun playing_advances_to_the_next_frame_without_a_press() {
        openRadar()
        await("Wollongong · 3:40 am", substring = true)

        composeRule.waitUntil(
            conditionDescription = "the loop advances from 3:40 to 1:40 with no key press",
            timeoutMillis = 10_000,
        ) { matches("Wollongong · 1:40 am", substring = true) }

        composeRule.onNodeWithText("Wollongong · 1:40 am", substring = true).assertIsDisplayed()
    }

    /**
     * The newest frame paints while the rest of the loop is still loading. The gate
     * holds every frame but the newest (`v2/radar/3`, 3:40 am) — the basemap and the
     * newest frame's tiles pass through — so the screen must reach READY, playing,
     * with the newest frame's time in both the header and the pill while the older
     * frames are held. Completing the gate releases them: they are prepended, and
     * the loop grows to every frame. A full walk then steps through all three frame
     * times in order and wraps back, proving the loop still runs oldest → newest —
     * it just starts painting at the newest.
     */
    @Test
    fun the_newest_frame_paints_while_the_rest_of_the_loop_is_still_loading() {
        val gate = CompletableDeferred<Unit>()
        tiles.fetchGate = { url ->
            if ("v2/radar/1/" in url || "v2/radar/2/" in url) gate.await()
        }

        openRadar()

        // READY on the newest frame while its older siblings are held.
        await("Wollongong · 3:40 am", substring = true)
        await("Pause")
        assertEquals(
            "the header and the time pill must both name the newest frame",
            2,
            timeNodes("3:40 am"),
        )
        assertTrue(
            "the held frames must not be on screen while their fetches are held",
            !matches("Wollongong · 1:40 am", substring = true) &&
                !matches("Wollongong · 2:40 am", substring = true),
        )

        gate.complete(Unit)

        // The held frames land and are prepended behind the 3:40 on screen; the
        // oldest frame is only reachable once every frame is in the loop.
        composeRule.waitUntil(
            conditionDescription = "the loop grows to include the held frames",
            timeoutMillis = 10_000,
        ) { matches("Wollongong · 1:40 am", substring = true) }

        // The loop still runs oldest → newest: a full walk steps through every
        // frame time in order and wraps back to where it paused.
        pauseTheLoop()
        val start = currentFrameTime()
        var frame = start
        repeat(SEEDED_FRAMES.size) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            frame = nextSeededFrame(frame)
            await("Wollongong · $frame", substring = true)
        }
        assertEquals("a full walk must return to the paused frame", start, frame)
    }

    /**
     * The LOADING branch, made observable by holding the metadata fetch open.
     * `TestRadarSource.weatherMaps()` is instantaneous in every other test, so this
     * is the only way the "Loading radar…" text can be seen; the assertion targets
     * the *text node*, deliberately not the zoom spinner's contentDescription, which
     * carries the same string.
     */
    @Test
    fun metadata_in_flight_shows_the_loading_radar_text() {
        val gate = CompletableDeferred<Unit>()
        radar.gate = gate

        openRadar()

        composeRule.waitUntil(
            conditionDescription = "the LOADING state shows the \"Loading radar…\" text",
            timeoutMillis = 10_000,
        ) { matches("Loading radar…") }
        composeRule.onNodeWithText("Loading radar…").assertIsDisplayed()

        gate.complete(Unit)

        await(attribution, substring = true)
        composeRule.waitUntil(timeoutMillis = 5_000) { !matches("Loading radar…") }
    }

    /**
     * OK during LOADING is inert: the fetch is already in flight, so there is
     * nothing to retry — restarting it would cancel the wait and re-request the
     * metadata plus every tile, and the hint would claim a failure that has not
     * happened. The gate is the only way LOADING is observable on this graph, so
     * it is also the only way to hold the load open and press OK underneath it.
     */
    @Test
    fun ok_during_loading_is_inert_and_does_not_restart_the_load() {
        val gate = CompletableDeferred<Unit>()
        radar.gate = gate

        openRadar()

        composeRule.waitUntil(
            conditionDescription = "the LOADING state shows the \"Loading radar…\" text",
            timeoutMillis = 10_000,
        ) { matches("Loading radar…") }
        assertTrue(
            "the OK hint must not offer Retry while the load is still in flight",
            !matches("Retry"),
        )

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        gate.complete(Unit)

        await(attribution, substring = true)
        assertEquals("an OK during Loading must not restart the load", 1, radar.calls)
    }

    /**
     * The bottom-left pill is the loop's position, not a second copy of the
     * header time: with ten known frames it reads "<time> · n/10", and a step
     * moves it while the header follows the same frame.
     */
    @Test
    @Config(qualifiers = "w200dp-h400dp-mdpi")
    fun the_map_pill_shows_the_loop_position_and_moves_with_frame_steps() {
        val gate = CompletableDeferred<Unit>()
        radar.gate = gate
        radar.maps = RadarMaps(
            host = "tilecache.rainviewer.com",
            pastFrames = (0 until 10).map { index ->
                RadarFrame(
                    timeSec = 1_757_000_400L + index * 60L,
                    path = "v2/radar/position-$index",
                )
            },
        )

        openRadar()
        // Hold the metadata until the canvas has reported its size, so the
        // budget keeps all ten frames rather than sizing from the fallback.
        composeRule.waitUntil(timeoutMillis = 10_000) { matches("Loading radar…") }
        composeRule.waitForIdle()
        gate.complete(Unit)

        val viewModel = ViewModelProvider(composeRule.activity)[RadarViewModel::class.java]
        composeRule.waitUntil(timeoutMillis = 10_000) {
            viewModel.state.value.frames.size == 10
        }
        pauseTheLoop()
        val stepsToFourth = (3 - viewModel.state.value.frameIndex + 10) % 10
        repeat(stepsToFourth) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }

        await("Wollongong · 1:43 am", substring = true)
        composeRule.onNodeWithText("4/10", substring = true).assertIsDisplayed()

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("Wollongong · 1:44 am", substring = true)
        composeRule.onNodeWithText("5/10", substring = true).assertIsDisplayed()
    }

    /**
     * The zoom spinner chip, on the real graph: a gate holds the new rung's tiles in
     * flight, so the chip is observable while they are outstanding and must clear
     * when they land. The old view stays visible throughout (the frame time is still
     * there behind the chip).
     */
    @Test
    fun a_zoom_fetch_in_flight_shows_a_spinner_chip_until_the_new_tiles_land() {
        openRadar()
        pauseTheLoop()

        val gate = CompletableDeferred<Unit>()
        tiles.fetchGate = { url ->
            // Only the next rung's basemap can be held: the rain is z7@512 at the
            // default rung and at the one above it alike, so those URLs don't move.
            if ("openstreetmap.org/9/" in url) gate.await()
        }

        press(KeyEvent.KEYCODE_DPAD_UP)

        composeRule.waitUntil(
            conditionDescription = "the zoom spinner chip is shown while the new tiles are in flight",
            timeoutMillis = 5_000,
        ) { loadingChips().isNotEmpty() }
        composeRule.onAllNodesWithContentDescription("Loading radar…")[0].assertIsDisplayed()
        assertTrue("the current frame must stay on screen while zooming", matches("Wollongong · ", substring = true))

        gate.complete(Unit)

        composeRule.waitUntil(
            conditionDescription = "the spinner chip clears once the new tiles land",
            timeoutMillis = 10_000,
        ) { loadingChips().isEmpty() }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            tiles.fetchedUrls.any { "openstreetmap.org/9/" in it }
        }
        assertTrue(
            "the z9 basemap must have been fetched for the new step",
            tiles.fetchedUrls.any { "openstreetmap.org/9/" in it },
        )
    }

    /**
     * A zoom-out answers the keypress with the new basemap and newest frame before
     * the rest of the loop is fetched. The gate holds every frame but the newest
     * (`v2/radar/3`, 3:40 am), so one Down must publish step −1 and that frame while
     * the older frames are still in flight; completing the gate lets them prepend,
     * growing the loop back to every frame without changing the time on screen.
     */
    @Test
    fun zooming_out_paints_the_newest_frame_at_the_new_step_before_the_older_loop_arrives() {
        openRadar()
        pauseTheLoop()
        val viewModel = ViewModelProvider(composeRule.activity)[RadarViewModel::class.java]
        composeRule.waitUntil(timeoutMillis = 10_000) {
            viewModel.state.value.frames.size == SEEDED_FRAMES.size
        }

        val gate = CompletableDeferred<Unit>()
        tiles.fetchGate = { url ->
            if ("v2/radar/1/" in url || "v2/radar/2/" in url) gate.await()
        }

        press(KeyEvent.KEYCODE_DPAD_DOWN)

        composeRule.waitUntil(
            conditionDescription = "the new zoom and its newest frame publish while older frames are held",
            timeoutMillis = 5_000,
        ) {
            val state = viewModel.state.value
            state.zoomStep == RadarRules.DEFAULT_ZOOM_STEP - 1 &&
                state.frames.size == 1 &&
                !state.tilesLoading
        }
        val zoomed = viewModel.state.value
        assertEquals(
            "the keypress must publish the new zoom step",
            RadarRules.DEFAULT_ZOOM_STEP - 1,
            zoomed.zoomStep,
        )
        assertEquals(
            "only the newest frame is in the loop while the older frames are held",
            listOf(1_757_007_600L),
            zoomed.frames.map { it.timeSec },
        )
        assertEquals("the newest frame is the one on screen", 0, zoomed.frameIndex)
        val painted = zoomed.currentFrame
        assertTrue(
            "the painted newest frame must carry tiles at the new step",
            painted != null && painted.tiles.isNotEmpty() && painted.tiles.keys.all { it.z == 7 },
        )
        assertTrue(
            "the zoomed-out basemap must be published with the newest frame",
            zoomed.osmTiles.isNotEmpty() && zoomed.osmTiles.keys.all { it.z == 7 },
        )
        assertTrue(
            "the newest frame must have been fetched at the zoomed-out step",
            tiles.fetchedUrls.any { "v2/radar/3/256/7/" in it },
        )
        await("Wollongong · 3:40 am", substring = true)
        assertEquals(
            "the header and the time pill must both name the newest frame",
            2,
            timeNodes("3:40 am"),
        )

        gate.complete(Unit)

        composeRule.waitUntil(
            conditionDescription = "the held frames prepend into the zoomed loop",
            timeoutMillis = 10_000,
        ) { viewModel.state.value.frames.size == SEEDED_FRAMES.size }
        val settled = viewModel.state.value
        assertEquals(
            "the settled zoomed loop runs oldest → newest",
            listOf(1_757_000_400L, 1_757_004_000L, 1_757_007_600L),
            settled.frames.map { it.timeSec },
        )
        assertEquals("the newest frame stays on screen as older frames prepend", 2, settled.frameIndex)
        await("Wollongong · 3:40 am", substring = true)

        // The completed loop still wraps from the newest frame to the oldest.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("Wollongong · 1:40 am", substring = true)
    }

    /**
     * ◀▶ step frames, and the frame time on screen is the proof: each press moves to
     * the next frame's own time, and Left wraps round to the last one.
     */
    @Test
    fun right_and_left_step_through_the_frames() {
        openRadar()
        await("Wollongong · 1:40 am", substring = true)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("Wollongong · 2:40 am", substring = true)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("Wollongong · 3:40 am", substring = true)
        // The list wraps at the ends, and so do the frames.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        await("Wollongong · 1:40 am", substring = true)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        await("Wollongong · 3:40 am", substring = true)
    }

    /**
     * Stepping frames pauses the loop: a user who scrubs to look at one moment must
     * not have it run away from under them, and the OK hint flips to "Play".
     */
    @Test
    fun stepping_a_frame_pauses_the_loop() {
        openRadar()
        await("Pause")

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("Play")
        // It opens on the newest frame, so Right wraps to the oldest.
        await("Wollongong · 1:40 am", substring = true)
    }

    /**
     * OK toggles play/pause, and it is an *action*, so a held OK must toggle once.
     *
     * The probe is the hint, which names the current state. The screen opens playing
     * ("Pause"), so a single press has to read "Play" afterwards; four presses would
     * be back to "Pause". The `isInitialPress` guard on the screen's own key handler
     * is what makes it a single toggle — and that guard is unreachable through
     * `performKeyInput`, which cannot send a repeat at all.
     */
    @Test
    fun a_held_ok_key_toggles_play_once() {
        openRadar()
        await("Pause")

        composeRule.activity.holdKey(KeyEvent.KEYCODE_DPAD_CENTER) { composeRule.waitForIdle() }

        await("Play")
        assertTrue("a four-event OK hold must toggle the loop once", !matches("Pause"))
    }

    /**
     * ▲▼ move the zoom ladder (the sanctioned Up/Down reuse, guidelines §1), and each
     * rung refetches both layers at that rung's zoom. The tile URLs are production
     * ones, so this asserts the real request shape: the radar layer is capped at the
     * provider's max zoom while the basemap follows the ladder.
     */
    @Test
    fun up_zooms_in_and_refetches_the_tiles_for_that_step() {
        openRadar()
        await(attribution, substring = true)
        val before = radarTileUrls()
        val cap = RadarRules.MAX_ZOOM

        press(KeyEvent.KEYCODE_DPAD_UP)

        composeRule.waitUntil(timeoutMillis = 5_000) { radarTileUrls().size > before.size }
        val after = radarTileUrls()
        assertTrue("zooming must fetch more tiles, not reuse the old ones", after.size > before.size)
        assertTrue(
            "the new tiles must be at the next zoom, was ${after.last()}",
            after.any { "/${cap + 1}/" in it || "/$cap/" in it },
        )
        // The basemap is what distinguishes the rung: the rain stays at the provider's
        // z7 cap, so z9 is the only evidence this step went one rung further.
        assertTrue(
            "the next rung's basemap must be fetched, got: " +
                tiles.fetchedUrls.filter { "openstreetmap" in it }.take(3),
            tiles.fetchedUrls.any { "openstreetmap.org/9/" in it },
        )

        // The ladder is clamped, so up to the top and back down the same number of
        // rungs ends on the default rung it started from.
        val viewModel = ViewModelProvider(composeRule.activity)[RadarViewModel::class.java]
        val toTop = RadarRules.ZOOM_STEP_MAX - RadarRules.DEFAULT_ZOOM_STEP
        repeat(toTop) { press(KeyEvent.KEYCODE_DPAD_UP) }
        repeat(toTop) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP
        }
        assertTrue(
            "the screen must still be showing radar at the default step",
            matches(attribution, substring = true),
        )
    }

    /**
     * The ladder's clamp, through the real screen: at the bottom end a further Down
     * neither changes the step nor starts a fetch, and the same at the top end. Each
     * successful rung is awaited by its new tile requests, so the no-fetch assertion
     * has a settled pipeline behind it.
     */
    @Test
    fun zooming_past_a_ladder_end_changes_nothing_and_fetches_nothing() {
        openRadar()
        pauseTheLoop()

        fun zoomAndAwaitNewTiles(keyCode: Int) {
            val before = tiles.fetchedUrls.size
            press(keyCode)
            composeRule.waitUntil(timeoutMillis = 10_000) { tiles.fetchedUrls.size > before }
        }

        // Down four times: rung +1 → -3, the bottom of the ladder.
        repeat(4) { zoomAndAwaitNewTiles(KeyEvent.KEYCODE_DPAD_DOWN) }
        val atTheBottom = tiles.fetchedUrls.size
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        settle()
        assertEquals("Down at the ladder end must not fetch", atTheBottom, tiles.fetchedUrls.size)

        // Up five times: -3 → +2, the top of the ladder.
        repeat(5) { zoomAndAwaitNewTiles(KeyEvent.KEYCODE_DPAD_UP) }
        val atTheTop = tiles.fetchedUrls.size
        press(KeyEvent.KEYCODE_DPAD_UP)
        settle()
        assertEquals("Up at the ladder end must not fetch", atTheTop, tiles.fetchedUrls.size)

        composeRule.onNodeWithText(attribution, substring = true).assertIsDisplayed()
        assertTrue("the frame must still be on screen", matches("Wollongong · ", substring = true))
    }

    /**
     * A step whose new radar tiles all fail keeps the current view and clears the
     * spinner. The fail is scoped to the new rung's 512 px radar requests; that rung's
     * basemap succeeds, so the guard under test is exactly the "no radar frames
     * landed" one.
     *
     * The test drops one rung first: at the top of the ladder a failed step and a
     * successful one would ask for the same basemap, so the proof below needs a rung
     * of headroom. "Keeps the current view" is then asserted through its consequence —
     * the failed step must not have moved the rung, so the next Up retries *the same*
     * step and asks for z8 again; a step that had silently advanced would ask for z9.
     */
    @Test
    fun a_step_whose_new_radar_tiles_all_fail_keeps_the_view_and_clears_the_spinner() {
        openRadar()
        pauseTheLoop()
        val viewModel = ViewModelProvider(composeRule.activity)[RadarViewModel::class.java]

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            viewModel.state.value.zoomStep == RadarRules.DEFAULT_ZOOM_STEP - 1
        }

        tiles.failWhen = { "/512/" in it }
        val before = tiles.fetchedUrls.size
        press(KeyEvent.KEYCODE_DPAD_UP)

        composeRule.waitUntil(timeoutMillis = 10_000) { tiles.fetchedUrls.size > before }
        composeRule.waitUntil(timeoutMillis = 10_000) { loadingChips().isEmpty() }
        assertEquals(
            "a failed step must not move the rung",
            RadarRules.DEFAULT_ZOOM_STEP - 1,
            viewModel.state.value.zoomStep,
        )
        composeRule.onNodeWithText(attribution, substring = true).assertIsDisplayed()
        assertTrue("the current frame must stay on screen", matches("Wollongong · ", substring = true))

        // The next press retries the same rung now that tiles work again.
        tiles.failWhen = { false }
        val beforeRetry = tiles.fetchedUrls.size
        press(KeyEvent.KEYCODE_DPAD_UP)

        composeRule.waitUntil(timeoutMillis = 10_000) { tiles.fetchedUrls.size > beforeRetry }
        val retryFetches = tiles.fetchedUrls.drop(beforeRetry)
        assertTrue(
            "a failed step must keep the current rung, so the retry asks for z8; asked: ${retryFetches.take(3)}",
            retryFetches.any { "openstreetmap.org/8/" in it },
        )
        assertTrue(
            "the failed step must not have advanced the ladder past the current rung",
            retryFetches.none { "openstreetmap.org/9/" in it },
        )
        composeRule.waitUntil(timeoutMillis = 10_000) { loadingChips().isEmpty() }
    }

    // ------------------------------------------------------------- hint taps

    /** The OK hint must toggle the loop exactly as the key does. */
    @Test
    fun tapping_the_ok_hint_toggles_play() {
        openRadar()
        await("Pause")

        composeRule.onNodeWithText("Pause").performClick()

        composeRule.waitUntil(
            conditionDescription = "tapping the OK hint pauses the loop",
            timeoutMillis = 10_000,
        ) { matches("Play") }
        composeRule.onNodeWithText("Play").assertIsDisplayed()
    }

    /** The ◀▶ hint must step to the next frame exactly as the key does. */
    @Test
    fun tapping_the_frames_hint_steps_to_the_next_frame() {
        openRadar()
        pauseTheLoop()

        val next = nextSeededFrame(currentFrameTime())

        composeRule.onNodeWithText("Frames").performClick()

        composeRule.waitUntil(
            conditionDescription = "tapping the Frames hint steps to $next",
            timeoutMillis = 10_000,
        ) { matches("Wollongong · $next", substring = true) }
        composeRule.onNodeWithText("Wollongong · $next", substring = true).assertIsDisplayed()
    }

    /** The ▲▼ hint must zoom and refetch at the next rung exactly as the key does. */
    @Test
    fun tapping_the_zoom_hint_refetches_the_next_rung() {
        openRadar()
        await(attribution, substring = true)
        pauseTheLoop()

        composeRule.onNodeWithText("Zoom").performClick()

        // The rain URL doesn't move between rungs (z7 is the provider's cap), so the
        // next rung's basemap zoom is what proves the tap took effect.
        composeRule.waitUntil(
            conditionDescription = "tapping the Zoom hint fetches the next rung's basemap",
            timeoutMillis = 10_000,
        ) { tiles.fetchedUrls.any { "openstreetmap.org/9/" in it } }
        assertTrue(
            "the tapped zoom must fetch the z9 basemap",
            tiles.fetchedUrls.any { "openstreetmap.org/9/" in it },
        )
    }

    /**
     * Back on Radar returns to Home. The navigator's BackHandler lives on the root
     * and is exercised through the real activity's dispatcher, so this covers the
     * screen's exit like the other screens' Back tests cover theirs.
     */
    @Test
    fun back_returns_to_home() {
        openRadar()
        await(attribution, substring = true)

        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        composeRule.waitUntil(
            conditionDescription = "Back on Radar returns to Home",
            timeoutMillis = 10_000,
        ) { matches(homeFirstRow) }
        composeRule.onNodeWithText(homeFirstRow).assertIsDisplayed()
        assertTrue("Radar must have closed", !matches(attribution, substring = true))
    }

    /**
     * With no saved location there is nothing to centre a radar on, so the screen
     * must ask for a location rather than claim the radar is unavailable and offer
     * Retry (which has nothing to reload). Frames and Zoom are inert without a
     * location, so they must not be offered; OK opens the flow that fixes it.
     */
    @Test
    fun no_location_radar_asks_for_a_location_and_ok_opens_add_location() {
        removeAllLocations()
        await("No saved location")

        // With no saved location Home shows Add location, then Radar as row 2.
        press(KeyEvent.KEYCODE_2)
        await("Add a location to use radar")
        assertTrue("Frames must not be offered without a location", !matches("Frames"))
        assertTrue("Zoom must not be offered without a location", !matches("Zoom"))
        assertTrue("a missing location is not a radar outage", !matches("Radar unavailable"))

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await("Search for an Australian place")
    }

    /**
     * The error state, and the recovery from it: a failing metadata fetch says so
     * rather than showing an empty map, and OK retries — which is the screen's one
     * affordance in that state.
     */
    @Test
    fun a_failing_radar_fetch_says_so_and_ok_retries_into_a_working_radar() {
        radar.failure = IOException("rainviewer is down")
        openRadar()
        await("Radar unavailable")
        await("Retry")

        radar.failure = null
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(attribution, substring = true)
        assertTrue("a recovered radar must not still show the error", !matches("Radar unavailable"))
        assertEquals("the retry must have re-asked the radar source", 2, radar.calls)
    }

    /**
     * With no frames published, the screen says so and offers Retry rather than
     * pretending — the state the rest of the suite runs the graph in.
     */
    @Test
    fun no_published_frames_says_so_rather_than_showing_an_empty_map() {
        radar.maps = RadarMaps(host = "tilecache.rainviewer.com", pastFrames = emptyList())

        openRadar()

        await("No radar frames")
        await("Retry")
    }

    /**
     * Routing excludes Radar from cycling, so `#` leaves the active location alone and
     * the radar stays on the same place. (That the key is *consumed* is asserted in
     * `MainActivityKeyFlowTest`; this test pins the routing decision's effect.)
     */
    @Test
    fun pound_on_radar_does_not_change_the_location() {
        // A second location, so "the location did not change" is a real assertion:
        // with only one saved location a cycling bug would set the same id back and
        // the check would pass regardless.
        runBlocking { locations.addCanberra() }
        openRadar()
        await(attribution, substring = true)
        val before = runBlocking { settings.activeLocationId.first() }

        press(KeyEvent.KEYCODE_POUND)
        settle()

        assertEquals(
            "pound on Radar must not cycle the active location",
            before,
            runBlocking { settings.activeLocationId.first() },
        )
        composeRule.onNodeWithText(attribution, substring = true).assertIsDisplayed()
    }

    private companion object {
        /** The three seeded frames' local times, in play order. */
        val SEEDED_FRAMES = listOf("1:40 am", "2:40 am", "3:40 am")

        /** A 1×1 PNG: the smallest thing `BitmapFactory` will decode. */
        val TINY_PNG: ByteArray = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
        )
    }
}
