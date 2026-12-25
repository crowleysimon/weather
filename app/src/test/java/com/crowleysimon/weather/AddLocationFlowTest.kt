package com.crowleysimon.weather

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.realGeocodeFixture
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.addlocationflow.AddLocationRobot
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.ui.screens.addlocation.AddLocationViewModel
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.util.concurrent.CountDownLatch
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Add location, end to end: the screen the family guidelines single out as the
 * cautionary example ("Weather's touch-only screen behind 142 green tests").
 *
 * It shipped with no keypad path at all and the whole-branch review is what caught
 * it, so every route in here is a *key*: reach the screen with OK from Home, let
 * the field take focus, type, then save with OK from the field or from the results
 * list. Nothing calls `performClick` and nothing calls the ViewModel directly. What
 * the save produced is then read back out of the real Room database and the real
 * DataStore, because "the row highlighted" is not proof that anything was written.
 *
 * The results themselves come from the real `OpenMeteoClient` over a
 * `MockWebServer` (see `ForecastTestServer`), so the search path under test is the
 * shipping one: real URL, real query parameters, real JSON decoding. A hand-written
 * result list would let the screen's parsing and numbering drift unnoticed.
 *
 * No location is seeded: the empty state's first row *is* "Add location", which is
 * the route a new user actually takes.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class AddLocationFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val addLocation = AddLocationRobot(activityRobot)

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var refresher: TestRefresher

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    private lateinit var server: ForecastTestServer

    private val addTitle = "Add location"
    private val firstResult = "Wollongong, New South Wales"
    private val secondResult = "Wollongong city centre, New South Wales · Wollongong"

    @Before
    fun setUp() {
        hiltRule.inject()
        server = ForecastTestServer()
        openMeteo.server = server
    }

    @After
    fun tearDown() {
        openMeteo.server = null
        server.close()
    }

    // ------------------------------------------------------- persisted fixtures

    private fun savedNames(): List<String> = runBlocking { locations.observeAll().first().map { it.name } }

    private fun savedCount(): Int = runBlocking { locations.count() }

    // ------------------------------------------------------------- reachability

    @Test
    fun the_search_field_takes_focus_so_the_keypad_can_type() {
        addLocation.openFromHome()

        addLocation.awaitSearchFieldFocus()
        assertTrue("the search field must own focus on entry", addLocation.searchFieldHasFocus())
    }

    /**
     * The IME gate, through the real key path. While the field has focus the global
     * `*` shortcut is disabled (guidelines §1), so the key must not navigate — a
     * screen that stole `*` from a user mid-word would still pass a render test.
     */
    @Test
    fun the_global_star_shortcut_is_ignored_while_the_field_has_focus() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        addLocation.press(KeyEvent.KEYCODE_STAR)

        addLocation.assertTextDisplayed(addTitle)
        assertTrue(
            "the Locations screen must not open behind the IME",
            !addLocation.matches("1 Wollongong, New South Wales", substring = true),
        )
    }

    /** ...and it comes back on the way out, so `*` works again on the next screen. */
    @Test
    fun leaving_the_screen_restores_the_global_shortcuts() {
        addLocation.openFromHome()
        addLocation.press(KeyEvent.KEYCODE_STAR)
        addLocation.assertTextDisplayed(addTitle)

        addLocation.back()
        addLocation.await("No saved location")

        addLocation.press(KeyEvent.KEYCODE_STAR)
        addLocation.await("No saved locations")
    }

    // ------------------------------------------------------------------- saving

    @Test
    fun ok_from_the_field_saves_the_first_result_and_closes() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        // Saving triggers a real refresh, so the server needs a forecast queued too.
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await(secondResult)

        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        // Back on Home: its first row is "1 Today" again now a location exists.
        addLocation.await("1 Today")
        assertTrue("the screen must close after saving", !addLocation.matches(addTitle))
        assertEquals(listOf("Wollongong"), savedNames())
        val id = runBlocking { locations.allActive().single().id }
        addLocation.awaitPersisted("the saved location to become active") {
            runBlocking { settings.activeLocationId.first() } == id
        }
        assertEquals(id, runBlocking { settings.activeLocationId.first() })
    }

    @Test
    fun down_moves_to_the_results_and_ok_saves_the_highlighted_row() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await(secondResult)

        // Down from the field hands focus to the results list; Down again moves to
        // the second row, so OK must save *that* one and not the first.
        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)
        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)
        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        // The save is written off the key press's stack; poll with idling between
        // reads so the assertion sees the write instead of racing it.
        addLocation.awaitPersisted("the highlighted row to be saved") {
            savedNames() == listOf("Wollongong city centre")
        }
        assertEquals(listOf("Wollongong city centre"), savedNames())
    }

    /**
     * F11. A result row is tappable and the tap runs the same save the key path runs:
     * the row's `onClick` and the field's OK both call `save(result)`. The row is
     * tapped by its label, and the proof is the real Room write plus the screen
     * closing, not the row's highlight.
     */
    @Test
    fun tapping_a_result_row_saves_it_like_ok_does() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        addLocation.clickText(firstResult)

        addLocation.await("1 Today")
        assertTrue("the screen must close after a tap-save", !addLocation.matches(addTitle))
        assertEquals(listOf("Wollongong"), savedNames())
    }

    /**
     * The regression, on the screen the family guidelines name. A four-event OK hold
     * must save one location, not four: `AddLocationScreen`'s `onPreviewKeyEvent`
     * guards on `isInitialPress`, and without it holding OK re-saves.
     */
    @Test
    fun a_held_ok_key_saves_exactly_one_location() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        addLocation.holdKeyIdlingBetweenEvents(KeyEvent.KEYCODE_DPAD_CENTER)

        addLocation.awaitPersisted("one saved location") { savedCount() == 1 }
        assertEquals("a four-event OK hold must save the place once", 1, savedCount())
    }

    /** An event that is only a repeat must not save at all. */
    @Test
    fun a_repeat_ok_event_saves_nothing() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        addLocation.pressRepeat(KeyEvent.KEYCODE_DPAD_CENTER)

        assertEquals("a repeat OK must not save", 0, savedCount())
        addLocation.assertTextDisplayed(addTitle)
    }

    /**
     * A quick OK after a correction must not save the row fetched for the old
     * query. `onQueryChange` left the previous list on screen until the new search
     * returned — the 300 ms debounce plus the round trip — while OK from the field
     * saves `state.results.firstOrNull()`: 0003 catches exactly that disagreement,
     * the field reading "wollongong," (the comma the T9 IME typed for the 1 key)
     * while the old "wollongong" rows are still listed. The corrected query's
     * response is gated here, so the OK below provably lands while the replacement
     * search is still out; releasing that response puts the new row back on
     * offer, and then OK saves it.
     */
    @Test
    fun ok_after_the_query_changes_saves_nothing_until_the_new_results_land() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await(secondResult)

        // The correction from the review shot, with the search for the corrected
        // query held at the client boundary: OK is pressed while the rows the
        // field no longer names are still saveable without the fix.
        val gate = CountDownLatch(1)
        server.requestGate = gate
        server.enqueue(realGeocodeFixture())
        addLocation.type(",")
        addLocation.awaitPersisted("the corrected query's search to leave the app") {
            server.requests.any { it.url.queryParameter("name") == "wollongong," }
        }

        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        // save() and onClose() are the same branch in the screen, so this screen
        // still being up pins the refusal; the count pins that no write went with
        // it.
        addLocation.assertTextDisplayed(addTitle)
        assertEquals("a stale row must not be saved", 0, savedCount())

        gate.countDown()
        server.requestGate = null
        addLocation.await(firstResult)
        // Saving triggers a real refresh, so the server needs a forecast queued too.
        server.enqueue(realForecastFixture())

        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        addLocation.await("1 Today")
        assertEquals(listOf("Wollongong"), savedNames())
    }

    // ---------------------------------------------------- digits and the IME gate

    /**
     * K20. A hardware digit while the field owns focus belongs to the field: the
     * screen adds no digit branch to `onPreviewKeyEvent`, so Compose's text field
     * turns the digit into a character. The digit pressed is `1`, the key that
     * would pick the first result once the list owns focus — a key outside the
     * field's own path could never fail. The field owning focus is asserted
     * first, so "the field, not the list, received the key" is pinned rather than
     * assumed.
     */
    @Test
    fun digits_type_into_the_focused_field_instead_of_firing_a_numbered_shortcut() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        // The digit makes the query "wollongong1", so its debounced search needs
        // a response too; the fixture answers any query.
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await(secondResult)

        assertTrue("the field must own focus before the digit", addLocation.searchFieldHasFocus())
        addLocation.press(KeyEvent.KEYCODE_1)

        addLocation.assertSearchFieldText("wollongong1")
        assertEquals("a digit must not activate the numbered result", 0, savedCount())
        addLocation.assertTextDisplayed(addTitle)
    }

    /**
     * K21. The IME gate is a focus gate, not a one-way latch. `#` is the global
     * shortcut this screen routes, so it is the one the gate's re-enable can be
     * read through: Down hands focus from the field to the results list, and the
     * next `#` must cycle the active location again.
     */
    @Test
    fun moving_focus_to_the_results_re_enables_the_global_shortcuts() {
        val firstId = runBlocking { locations.addSample("Wollongong") }
        val secondId = runBlocking { locations.addSample("Canberra") }
        addLocation.openFromLocations(firstRow = "1 Wollongong, New South Wales · Active", savedRows = 2)
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        val before = runBlocking { settings.activeLocationId.first() }
        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("Down must hand focus to the results list", !addLocation.searchFieldHasFocus())

        addLocation.press(KeyEvent.KEYCODE_POUND)

        // MainActivity's cycle starts from the first place when no id is stored and
        // otherwise steps to the next row, exactly as the two assignments follow.
        val expected = if (before == secondId) firstId else secondId
        addLocation.awaitPersisted("the active location to cycle after the focus move") {
            runBlocking { settings.activeLocationId.first() } == expected
        }
        assertEquals(expected, runBlocking { settings.activeLocationId.first() })
    }

    // ---------------------------------------------------------- focus round trip

    /**
     * The other half of the Down handshake. Down hands focus from the field to the
     * results list, but `DpadList`'s Up on the first row wraps to the *last* row by
     * default, so nothing ever hands it back and the query cannot be edited again
     * without leaving the screen and retyping it. The screen's `onVerticalMove` hook
     * must consume the key and refocus the field instead of wrapping.
     *
     * The failed half is asserted first so the pass cannot be credited to the list
     * already holding selectable focus, and the refocused field is then *used* — a
     * fresh keystroke has to extend the query and leave as a new debounced search.
     */
    @Test
    fun up_from_the_first_result_returns_focus_to_the_search_field() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await(secondResult)

        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("Down must hand focus to the results list", !addLocation.searchFieldHasFocus())

        addLocation.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("Up from the first result must return focus to the field", addLocation.searchFieldHasFocus())

        // The new keystroke is the proof the field is live again: the next debounced
        // search has to leave the app carrying the edited query.
        server.enqueue(realGeocodeFixture())
        addLocation.type("x")

        val deadline = SystemClock.uptimeMillis() + 5_000
        while (
            SystemClock.uptimeMillis() < deadline &&
            server.requests.none { it.url.queryParameter("name") == "wollongongx" }
        ) {
            addLocation.waitForIdle()
        }
        assertTrue(
            "typing after Up must run a new search for the edited query",
            server.requests.any { it.url.queryParameter("name") == "wollongongx" },
        )
    }

    // -------------------------------------------------------------- the nine cap

    /**
     * N62. Save is an advertisement, so it may only appear when OK would really
     * save. At nine places nothing can, and with an empty query there is no result
     * to save, so both states must offer the honest Back action instead. The cap
     * notice also belongs under the field: below the list it was clipped away.
     * Back on Locations the cap hides the Add row, and freeing a slot restores both
     * the row and the save.
     */
    @Test
    fun save_is_offered_only_when_a_result_can_actually_be_saved() {
        runBlocking {
            repeat(8) { i -> locations.addSample("Place $i") }
        }
        addLocation.openFromLocations(firstRow = "1 Place 0, New South Wales · Active", savedRows = 8)

        // The count can reach the cap while the screen is open; the screen still
        // has to stop advertising Save as soon as it does.
        runBlocking { locations.addSample("Place 8") }
        addLocation.await("Location limit reached (9)")

        // 0002: an empty query has nothing to save, so the bar must not say Save.
        addLocation.assertTextDoesNotExist("Save")
        addLocation.assertTextDisplayed("Back")

        // 0037: at the cap the notice belongs under the field, before the rows.
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.await("Location limit reached (9)")
        addLocation.assertTextDoesNotExist("Save")
        val capTop = addLocation.textTop("Location limit reached (9)")
        val resultTop = addLocation.textTop(firstResult)
        assertTrue("the cap notice must sit above the results", capTop < resultTop)

        // Nothing on this list can be saved, so no row may look selected or numbered.
        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)
        addLocation.assertTextDisplayed(firstResult)
        addLocation.assertResultNotSelected(firstResult)
        addLocation.assertTextDoesNotExist("1 $firstResult")

        // OK on the unselectable list performs the Back action the bar names.
        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)
        addLocation.await("1 Place 0, New South Wales · Active")
        assertEquals("OK at the cap must not save", 9, savedCount())

        // The cap hides the Add row and says how to free a slot instead.
        addLocation.await("9 of 9", substring = true)
        addLocation.assertTextDisplayed("Delete one to add another")
        addLocation.assertTextCount("Add location", 0)

        // Freeing a slot makes Save real again: the Add row returns and OK persists.
        val oldest = runBlocking { locations.observeAll().first().first() }
        runBlocking { locations.delete(oldest.id) }
        addLocation.await("8 of 9", substring = true)
        addLocation.assertTextDisplayed("Add location")

        // The freed slot is the last row, so OK reopens Add location from here.
        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)
        addLocation.awaitSearchFieldInput()
        addLocation.clearSearchField()
        server.enqueue(realGeocodeFixture())
        // Saving triggers a real refresh, so the server needs a forecast queued too.
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.assertTextDisplayed("Save")
        addLocation.assertTextDoesNotExist("Location limit reached (9)")

        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        addLocation.await("1 Place 1, New South Wales")
        addLocation.awaitPersisted("the freed slot to take the saved result") { savedCount() == 9 }
        assertEquals("the freed slot must take the saved result", 9, savedCount())
        assertTrue("Wollongong must be saved", "Wollongong" in savedNames())
    }

    // ------------------------------------------------------------------ debounce

    /**
     * N65. The debounce is real elapsed time in this harness. Two chunks typed
     * inside the 300 ms window must reach Open-Meteo once, and clearing the field
     * is a local clear that must not reach it at all. The second chunk is one
     * character so the two calls stay well inside the window.
     */
    @Test
    fun rapid_typing_debounces_to_one_search_and_clearing_does_not_search() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())

        addLocation.type("wollong")
        addLocation.type("ong")

        addLocation.await(firstResult)
        // The debounced request carries the *final* query. Wait for it (idling so the
        // delayed coroutine actually runs) rather than for the first response, so the
        // count below is read after the 300 ms window closed and every request the
        // typed query could produce has left the app.
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < deadline && finalQueryRequest() == null) {
            addLocation.waitForIdle()
        }
        assertTrue(
            "the debounced search for the final query never left the app",
            finalQueryRequest() != null,
        )
        assertEquals(
            "rapid typing must collapse to a single search request",
            1,
            searchRequestCount(),
        )

        addLocation.clearSearchField()

        addLocation.assertTextDoesNotExist(firstResult)

        // A clear that (wrongly) scheduled a debounced search leaves a delayed task
        // behind; reading the count before the window could close would let the
        // stray request through. The marker is posted past the debounce on the same
        // looper, so when it runs, every task the clear could schedule inside the
        // window has already run: waiting for the marker is waiting out the window.
        var windowElapsed = false
        Handler(Looper.getMainLooper()).postDelayed(
            { windowElapsed = true },
            AddLocationViewModel.DEBOUNCE_MS + 100,
        )
        val clearDeadline = SystemClock.uptimeMillis() + 5_000
        while (!windowElapsed && SystemClock.uptimeMillis() < clearDeadline) {
            addLocation.waitForIdle()
        }
        assertTrue("the debounce window must elapse before the count is read", windowElapsed)

        // A stray request is recorded on the client's IO dispatcher, so give that a
        // short settle before reading the count; the family's negative-assertion
        // idiom (RadarFlowTest.settle) can only false-pass, and the window above is
        // what makes the double request actually due.
        repeat(10) {
            addLocation.waitForIdle()
            Thread.sleep(5)
        }

        // The one queued response was consumed by the debounced search, so a second
        // request would have nothing to answer it; the count is what proves none
        // was sent, not the absence of results.
        assertEquals("clearing the field must not search", 1, searchRequestCount())
    }

    private fun searchRequestCount(): Int =
        server.requests.count { it.url.encodedPath == "/v1/search" }

    private fun finalQueryRequest() =
        server.requests.firstOrNull { it.url.queryParameter("name") == "wollongong" }

    // -------------------------------------------------------------- real wiring

    /**
     * A location added through the UI has to reach the rest of the app: the save
     * activates it, refreshes *that* location through the shared `RefreshState`, and
     * once a forecast lands in Room for it, Home renders it. Each of those three is
     * asserted against the real store rather than a ViewModel field.
     */
    @Test
    fun a_saved_location_drives_a_real_forecast_read_on_home() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        server.enqueue(realForecastFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)
        addLocation.press(KeyEvent.KEYCODE_DPAD_CENTER)

        // 1. The refresh ran for the location that was just saved.
        addLocation.awaitPersisted("the refresh to run for the saved location") {
            refresher.lastRefreshedId != null
        }
        val savedId = runBlocking { locations.allActive().single().id }
        assertEquals(savedId, refresher.lastRefreshedId)
        // lastRefreshedId records request admission, not its settled Room write.
        // Success closes Add location only after that refresh has completed.
        addLocation.await("1 Today")

        // 2. A forecast for that same id makes Home read it out of the real Room.
        runBlocking { forecasts.saveSample(locations.get(savedId)!!) }

        // 3. Home, reading the real graph, shows it.
        addLocation.await("9.7°")
        addLocation.assertTextDisplayed("Wollongong, New South Wales")
        addLocation.assertTextDisplayed("Overcast")
    }

    // -------------------------------------------------------------- empty/error

    @Test
    fun a_search_with_no_matches_says_so() {
        addLocation.openFromHome()
        server.enqueue("""{"generationtime_ms":0.1}""")
        addLocation.type("nowhere")
        addLocation.await("No places found")
    }

    /**
     * 0018/0019b. A no-match search used to leave the keypad trapped: the field
     * kept focus, Down was gated on there being rows, and the Results hint was
     * inert. Down and the hint now both hand focus to DpadList's empty box, which
     * lifts the IME gate, so Back can close the screen.
     */
    @Test
    fun no_matches_still_leave_the_field_so_back_closes_the_screen() {
        addLocation.openFromHome()
        server.enqueue("""{"generationtime_ms":0.1}""")
        addLocation.type("nowhere")
        addLocation.await("No places found")

        assertTrue("the field must own focus before Down", addLocation.searchFieldHasFocus())
        addLocation.assertTextDisplayed("Results")

        addLocation.press(KeyEvent.KEYCODE_DPAD_DOWN)

        assertFalse("Down must leave the field even with no rows", addLocation.searchFieldHasFocus())
        addLocation.assertHintBarHidden()

        // Up from the empty list's box returns to the field, where the IME owns
        // Back: the bar names that key's real action.
        addLocation.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(addLocation.searchFieldHasFocus())
        addLocation.assertTextDisplayed("Erase")

        // The advertised results route is live too, despite having zero rows.
        addLocation.clickText("Results")
        assertFalse(addLocation.searchFieldHasFocus())

        addLocation.back()

        addLocation.await("No saved location")
        assertEquals(0, savedCount())
    }

    @Test
    fun a_failed_search_says_so_rather_than_crashing() {
        addLocation.openFromHome()
        server.enqueueError()
        addLocation.type("wollongong")
        addLocation.await("Search failed")
    }

    /** The screen really did reach the real geocoding API, with the documented query. */
    @Test
    fun the_search_asks_open_meteo_for_australian_places() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        val request = server.requests.last { it.url.encodedPath.contains("search") }
        assertEquals("/v1/search", request.url.encodedPath)
        assertEquals("wollongong", request.url.queryParameter("name"))
        assertEquals("AU", request.url.queryParameter("countryCode"))
        assertTrue(
            "the app must identify itself to the tile/forecast provider",
            request.header("User-Agent").orEmpty().startsWith("Weather/"),
        )
    }

    @Test
    fun back_hides_the_keyboard_before_closing_the_screen() {
        addLocation.openFromHome()

        // The field owns focus on entry, so the IME is up: the state the family
        // contract says the first Back must close the keyboard, not the screen.
        addLocation.awaitSearchFieldFocus()
        assertTrue("the search field must own focus on entry", addLocation.searchFieldHasFocus())

        addLocation.back()

        // First Back: keyboard down (field loses focus), screen still up.
        addLocation.awaitSearchFieldFocusLoss()
        assertTrue("the first Back must move focus off the search field to hide the IME", !addLocation.searchFieldHasFocus())
        addLocation.assertTextDisplayed(addTitle)
        assertTrue("the screen must stay up after the first Back", addLocation.matches(addTitle))

        addLocation.back()

        // Second Back: now the screen closes.
        addLocation.await("No saved location")
        assertTrue("the screen must close after the second Back", !addLocation.matches(addTitle))
    }

    @Test
    fun back_closes_the_screen_without_saving() {
        addLocation.openFromHome()
        server.enqueue(realGeocodeFixture())
        addLocation.type("wollongong")
        addLocation.await(firstResult)

        addLocation.back()

        addLocation.await("No saved location")
        assertEquals(0, savedCount())
    }
}
