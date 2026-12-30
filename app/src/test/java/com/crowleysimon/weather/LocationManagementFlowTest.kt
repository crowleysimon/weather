package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.holdKey
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.testing.saveSampleAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Managing saved locations end to end: choosing the active one, and deleting one.
 *
 * `LocationsScreenTest` and `LocationsMoreScreenTest` cover both composables with
 * constructed ViewModels over a real in-memory database, which is a good deal of the
 * behaviour — but both hand the screen a `SettingsStore` the test owns and both use
 * an inline Room query executor, so neither can see the three things that only exist
 * in the running app:
 *
 *  - `*` on the Locations screen is a *global* key routed by `AppController`, with the
 *    screen registering a key override. A render test supplies that handler directly,
 *    so it cannot show which location the override routed for.
 *  - choosing a location writes the real DataStore key that `HomeViewModel` and
 *    `TodayViewModel` observe, so "set active" has to show up as a *different place's
 *    weather* on Home. The two locations are seeded with different temperatures
 *    precisely so that swap is a number changing, not just a title changing.
 *  - deleting is destructive: it must remove the row from the real database *and* its
 *    forecast rows, and deleting the *active* one must clear the selection — which is
 *    the difference between the app recovering to its empty state and Home staring at
 *    a place that no longer exists.
 *
 * The confirmation is a real dialog *window*, which `Activity.dispatchKeyEvent` cannot
 * reach (there is no window-manager focus routing in the JVM harness), so the dialog
 * buttons are activated with `performClick`, which is the same click path a centre
 * press takes. Everything that navigates *to* the dialog is a key.
 *
 * Note on the location's *name*: the more screen's header and its delete confirmation
 * both name the location they are acting on (`LocationsMoreScreenTest` asserts both).
 * Nothing here repeats that assertion, because the identity of the acted-on location is
 * proved through its effect on the store, which is the stronger claim anyway.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class LocationManagementFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    private val homeFirstRow = "1 Today"
    private val wollongongActive = "1 Wollongong, New South Wales · Active"
    private val canberraRow = "2 Canberra, Australian Capital Territory"
    private val canberraActive = "2 Canberra, Australian Capital Territory · Active"
    private val moreScreenFirstRow = "1 Set as active"
    private val deleteRow = "2 Delete"

    private lateinit var wollongongId: String
    private lateinit var canberraId: String

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            wollongongId = locations.addSample()
            forecasts.saveSample(locations.get(wollongongId)!!)
            canberraId = locations.addCanberra()
            // A different reading, so "Home follows the active location" is a number
            // changing rather than a title changing.
            forecasts.saveSampleAt(locations.get(canberraId)!!, 21.3)
            // Adding a place through the UI also makes it the active one, so the list
            // starts with a real selection. Home falls back to the first location when
            // the key is empty, but then no row carries the "Active" marker the
            // screen is supposed to show.
            settings.setActiveLocationId(wollongongId)
        }
        await("9.7°")
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun openLocations() {
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        // Matched on a prefix: which row carries the "Active" marker depends on what
        // the test has already selected, and the first row is there either way.
        await("1 Wollongong, New South Wales", substring = true)
    }

    /** The `*`-routed "more" screen for the row currently highlighted. */
    private fun openMore() {
        press(KeyEvent.KEYCODE_STAR)
        await(moreScreenFirstRow)
    }

    /** The list with the highlight on Canberra. */
    private fun highlightCanberra() {
        openLocations()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithText(canberraRow).assertIsDisplayed()
    }

    private fun savedNames(): List<String> =
        runBlocking { locations.observeAll().first().map { it.name } }

    private fun activeId(): String? = runBlocking { settings.activeLocationId.first() }

    /**
     * Waits for the stored selection to become [id]. Deleting the active location
     * clears the store only after the row is already gone — `delete()` commits the
     * Room delete first and only then reads and rewrites the DataStore — so
     * asserting straight after the list update races the clear.
     *
     * Each poll attempt performs a node query first: the clear is a DataStore write
     * queued on the delete coroutine, so it needs the main looper to move, and
     * `waitUntil`'s own polling does not move it here — a node query does
     * (`getRoots` -> `waitForIdle`). A loop that only read the store never let the
     * write land (rss 961613a / family note, 2026-09-30).
     */
    private fun awaitActiveId(id: String?) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onRoot().assertExists()
            activeId() == id
        }
    }

    /** The delete confirmation, opened with keys from the more screen. */
    private fun openDeleteDialog() {
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        await(deleteRow)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Delete location?")
    }

    // ---------------------------------------------------------- choosing active

    /**
     * The end-to-end property: OK on a row writes the real preference, the row marks
     * itself, and Home re-reads for a *different place*.
     */
    @Test
    fun ok_on_a_location_row_makes_it_active_and_home_follows() {
        highlightCanberra()

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(canberraActive)
        assertEquals(canberraId, activeId())
        back()
        await("1 Locations")
        back()
        await("21.3°")
        composeRule.onNodeWithText("Canberra, Australian Capital Territory").assertIsDisplayed()
        assertTrue("Home must leave the old location behind", !matches("9.7°"))
    }

    /** ...and the marker follows the written selection rather than the row order. */
    @Test
    fun the_active_marker_follows_the_written_selection() {
        highlightCanberra()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await(canberraActive)

        back()
        await("1 Locations")
        back()
        await(homeFirstRow)
        openLocations()

        composeRule.onNodeWithText(canberraActive).assertIsDisplayed()
        assertTrue(
            "the previously active row must lose its marker",
            !matches("1 Wollongong, New South Wales · Active"),
        )
    }

    /** The numbered shortcut reaches the same place, by the documented digit path. */
    @Test
    fun a_numbered_shortcut_activates_that_location() {
        openLocations()

        press(KeyEvent.KEYCODE_2)

        await(canberraActive)
        assertEquals(canberraId, activeId())
    }

    /**
     * A repeat digit must not activate. The shortcut is an action, so a repeat
     * arriving without its initial press cannot change anything — and that is the
     * guard `DpadList` applies, which no single-press test can see.
     */
    @Test
    fun a_repeat_digit_does_not_activate_a_location() {
        openLocations()

        composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2, repeatCount = 3)
        composeRule.waitForIdle()

        assertTrue("a repeat digit must not change the selection", !matches(canberraActive))
        assertEquals(wollongongId, activeId())
    }

    // ------------------------------------------------------------- the more screen

    /**
     * `*` is a global key `AppController` routes, and the Locations screen installs
     * the override that decides *which* location the more screen is for.
     *
     * The probe is that override's effect rather than the screen's title: the more
     * screen's action is pressed with a key and the store has to change to the
     * highlighted location's id. A routing bug that sent the wrong id, or none,
     * fails here.
     */
    @Test
    fun star_routes_the_more_screen_to_the_highlighted_location() {
        highlightCanberra()
        openMore()

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(canberraActive)
        assertEquals(canberraId, activeId())
    }

    /**
     * A held `*` must push exactly one screen. The probe is stack depth, not a
     * counter: one Back lands on the Locations list only if exactly one screen was
     * pushed, and a second Back is Home.
     */
    @Test
    fun a_held_star_key_pushes_exactly_one_screen() {
        openLocations()

        composeRule.activity.holdKey(KeyEvent.KEYCODE_STAR)
        await(moreScreenFirstRow)

        back()
        await(wollongongActive)
        back()
        await("1 Locations")
        back()
        await(homeFirstRow)
    }

    /** `#` cycles the active location from this screen too, and the marker follows. */
    @Test
    fun pound_cycles_the_active_location_from_the_locations_list() {
        openLocations()

        press(KeyEvent.KEYCODE_POUND)

        await(canberraActive)
        assertEquals(canberraId, activeId())
    }

    /** The override is cleared on the way out, so `*` opens More again next time. */
    @Test
    fun star_still_routes_to_more_after_leaving_and_returning() {
        highlightCanberra()
        openMore()
        back()
        await(canberraRow)

        openMore()

        composeRule.onNodeWithText(moreScreenFirstRow).assertIsDisplayed()
    }

    @Test
    fun set_active_from_the_more_screen_writes_the_store_and_closes() {
        highlightCanberra()
        openMore()

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await(canberraActive)
        assertEquals(canberraId, activeId())
        assertTrue("the more screen must close after setting active", !matches(moreScreenFirstRow))
    }

    /**
     * N49. The more screen names the place it is acting on, in the header and in the
     * destructive prompt — the exact strings, not only the id that reached the store.
     * The delete tests above prove identity through the store effect, which cannot
     * catch a prompt that blanks the name: a dialog reading "Remove  and its
     * forecast?" would pass every one of them.
     */
    @Test
    fun the_more_screen_and_its_delete_prompt_name_the_highlighted_location() {
        highlightCanberra()
        openMore()

        // The header renders the subtitle with its own leading spacing, so the name
        // is matched as a substring (the screen test does the same).
        await("Canberra, Australian Capital Territory", substring = true)
        composeRule.onNodeWithText("Canberra, Australian Capital Territory", substring = true).assertIsDisplayed()
        assertTrue("the header must not still name Wollongong", !matches("Wollongong", substring = true))

        openDeleteDialog()

        await("Remove Canberra, Australian Capital Territory and its forecast?")
        composeRule.onNodeWithText("Remove Canberra, Australian Capital Territory and its forecast?").assertIsDisplayed()
    }

    /**
     * Two Australian suburbs can share a name — Richmond is in both NSW and
     * Tasmania — so the name alone leaves the Home header, the saved rows and the
     * delete prompt looking identical. Each has to carry the state the add search
     * showed, or the user cannot tell which forecast `#` will switch to, or which
     * place Delete is about to remove.
     */
    @Test
    fun same_named_places_are_told_apart_by_their_state() {
        runBlocking {
            locations.observeAll().first().forEach { locations.delete(it.id) }
            val richmondNsw = locations.add(
                GeoResult("Richmond", "New South Wales", -33.60, 150.75, "Australia/Sydney"),
            )
            locations.add(
                GeoResult("Richmond", "Tasmania", -42.74, 147.44, "Australia/Hobart"),
            )
            settings.setActiveLocationId(richmondNsw)
        }

        await("Richmond, New South Wales")
        composeRule.onNodeWithText("Richmond, New South Wales").assertIsDisplayed()

        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Richmond, New South Wales · Active")
        composeRule.onNodeWithText("1 Richmond, New South Wales · Active").assertIsDisplayed()
        composeRule.onNodeWithText("2 Richmond, Tasmania").assertIsDisplayed()

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        openMore()
        // The more screen's subtitle names the place, so match it as a substring.
        await("Richmond, Tasmania", substring = true)
        openDeleteDialog()
        await("Remove Richmond, Tasmania and its forecast?")
        composeRule.onNodeWithText("Remove Richmond, Tasmania and its forecast?").assertIsDisplayed()
    }

    // ------------------------------------------------------------------ deleting

    /**
     * The destructive path, end to end: the dialog asks, Cancel is offered and
     * focused by default (a D-pad user must not delete by reflex), and confirming
     * removes the location from the real database, from the list, and takes its
     * forecast rows with it.
     */
    @Test
    fun confirming_the_dialog_deletes_the_location_from_the_database_and_the_list() {
        highlightCanberra()
        openMore()
        openDeleteDialog()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()

        composeRule.onNodeWithText("Delete").performClick()

        await(wollongongActive)
        assertEquals(listOf("Wollongong"), savedNames())
        assertTrue("the deleted row must leave the list", !matches(canberraRow))
        assertEquals(0, runBlocking { forecasts.observeDaily(canberraId).first().size })
    }

    /** Cancelling keeps the location — the dialog is the only thing that was opened. */
    @Test
    fun cancelling_the_dialog_keeps_the_location() {
        highlightCanberra()
        openMore()
        openDeleteDialog()

        composeRule.onNodeWithText("Cancel").performClick()

        await(moreScreenFirstRow)
        assertEquals(listOf("Wollongong", "Canberra"), savedNames())
    }

    /**
     * Deleting the location that is *active* has to clear the stored selection, or
     * the next read would be a dangling id. The app then falls back to the first
     * remaining location, and Home shows *that* place — not the deleted one, and not
     * an empty screen.
     */
    @Test
    fun deleting_the_active_location_clears_the_selection_and_home_falls_back() {
        openLocations()
        openMore()
        openDeleteDialog()

        composeRule.onNodeWithText("Delete").performClick()

        // Wollongong is gone, so the remaining row takes the first slot and
        // becomes the fallback active place while the stored selection is cleared.
        await("1 Canberra, Australian Capital Territory · Active")
        awaitActiveId(null)
        assertNull("the stale selection must be cleared", activeId())
        back()
        await("1 Locations")
        back()
        await("21.3°")
        composeRule.onNodeWithText("Canberra, Australian Capital Territory").assertIsDisplayed()
    }

    /**
     * ...and with nothing left to fall back to, Home is the empty state a new user
     * sees, with a first action row rather than a blank screen (guidelines §1).
     */
    @Test
    fun deleting_the_last_location_leaves_home_at_its_empty_state() {
        // Seeded away so the UI delete below is the one that empties the app.
        runBlocking { locations.delete(canberraId) }
        openLocations()
        openMore()
        openDeleteDialog()

        composeRule.onNodeWithText("Delete").performClick()

        await("No saved locations")
        back()
        await("1 Locations")
        back()
        await("No saved location")
        composeRule.onNodeWithText("Press OK to add one").assertIsDisplayed()
        awaitActiveId(null)
        assertNull(activeId())
        assertEquals(emptyList<String>(), savedNames())
    }

    /**
     * A held OK on the delete row must open one dialog, not one per repeat. The
     * action key's `isInitialPress` guard is what stops a held OK from stacking
     * dialogs, and a stacked dialog is exactly the failure that leaves a user unsure
     * what they just agreed to.
     */
    @Test
    fun a_held_ok_key_opens_one_delete_dialog() {
        highlightCanberra()
        openMore()
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        composeRule.activity.holdKey(KeyEvent.KEYCODE_DPAD_CENTER)

        await("Delete location?")
        composeRule.onNodeWithText("Delete location?").assertIsDisplayed()
        // One dialog means one title and one button pair; a second would double them.
        assertEquals(
            "a four-event OK hold must open one dialog",
            1,
            composeRule.onAllNodesWithText("Delete location?").fetchSemanticsNodes().size,
        )
    }

    // ---------------------------------------------- the Add row and the nine cap

    /**
     * N36. The no-locations state is two things, not one: the message and the Add
     * row that is the way forward (guidelines §1 — never a blank screen, and the way
     * forward is an explicit first action row, not an auto-navigation). The tier-4
     * test asserted only the message, and the row itself was tier 3; this pins both
     * halves of the render plus the row's starting selection.
     */
    @Test
    fun the_no_locations_state_renders_the_message_and_the_selected_add_row() {
        removeAllLocations()
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("No saved locations")

        composeRule.onNodeWithText("No saved locations").assertIsDisplayed()
        composeRule.onNodeWithText("Add location").assertIsDisplayed()
        assertRowSelected("Add location")
    }

    /**
     * N37. With no places saved the Add row is the only row and starts selected, so
     * OK through the Activity's real key path opens Add location. The destination is
     * asserted by the field placeholder, text only that screen renders.
     */
    @Test
    fun ok_on_the_only_add_row_opens_add_location_with_no_saved_locations() {
        removeAllLocations()
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("No saved locations")
        assertRowSelected("Add location")

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await("Search for an Australian place")
    }

    /**
     * N37 again, with places saved: the Add row sits after them, Down reaches it and
     * OK activates it like any other row.
     */
    @Test
    fun down_to_the_add_row_and_ok_opens_add_location_with_saved_locations() {
        openLocations()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("Add location")

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        await("Search for an Australian place")
    }

    // ----------------------------------------------------------- global keys

    /**
     * K15 on the Locations list. Its last row is the Add row rather than a fifth
     * numbered screen, so the wrap is asserted across the saved/Add boundary in both
     * directions: Up from the first row lands on Add, Down from Add returns.
     */
    @Test
    fun up_from_the_first_row_wraps_to_the_add_row_and_down_wraps_back() {
        openLocations()
        assertRowSelected("1 Wollongong, New South Wales")

        press(KeyEvent.KEYCODE_DPAD_UP)
        assertRowSelected("Add location")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("1 Wollongong, New South Wales")
    }

    /**
     * K12. At the shipping cap of nine saved places the Add row is gone, so the
     * list is nine rows: digit `9` reaches the ninth place and Down from it wraps to
     * the first row rather than landing on an Add row that cannot save.
     */
    @Test
    fun the_ninth_row_is_the_last_row_at_the_cap() {
        runBlocking { (0 until 7).map { locations.addSample("Place $it") } }
        openLocations()

        composeRule.onNodeWithText("9 Place 6, New South Wales").assertIsDisplayed()
        composeRule.onAllNodesWithText("Add location").assertCountEquals(0)

        press(KeyEvent.KEYCODE_9)

        assertRowSelected("9 Place 6, New South Wales")
        await("9 Place 6, New South Wales · Active")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("1 Wollongong, New South Wales")
    }

    /**
     * The Locations header carries the count and cap ("9 of 9"), the Add row is not
     * rendered at the cap, and a line says how to free a slot. Without the Add row
     * there is nothing for OK to open: a search screen must not appear.
     */
    @Test
    fun at_nine_places_the_header_shows_the_cap_and_ok_cannot_open_add_location() {
        runBlocking { (0 until 7).map { locations.addSample("Place $it") } }
        openLocations()

        await("9 of 9", substring = true)
        composeRule.onNodeWithText("Delete one to add another").assertIsDisplayed()
        composeRule.onAllNodesWithText("Add location").assertCountEquals(0)

        // The ninth place is the last row: Down wraps to the first, and OK there
        // activates it instead of reaching a search screen.
        press(KeyEvent.KEYCODE_9)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertRowSelected("1 Wollongong, New South Wales")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.onAllNodesWithText("Search for an Australian place").assertCountEquals(0)
        await("9 of 9", substring = true)
    }

    /**
     * K10, the highlight half. The digit shortcut activates the row *and* moves the
     * highlight onto it; the activation was asserted elsewhere, this is the move.
     */
    @Test
    fun a_digit_moves_the_highlight_to_the_activated_row() {
        runBlocking { locations.addSample("Melbourne") }
        openLocations()
        assertRowSelected("1 Wollongong, New South Wales")

        press(KeyEvent.KEYCODE_2)

        await(canberraActive)
        assertEquals(canberraId, activeId())
        assertRowSelected("2 Canberra, Australian Capital Territory")
    }

    /**
     * K10, the consequence the move exists for: `*` on Locations routes the More
     * screen by the highlighted row, so after digit `2` More must be Canberra's.
     * With the highlight left on row 1 it opens Wollongong's instead — the screen's
     * own text and the store write its action performs both catch that.
     */
    @Test
    fun star_after_a_digit_moves_the_more_target_to_the_activated_row() {
        runBlocking { locations.addSample("Melbourne") }
        openLocations()

        press(KeyEvent.KEYCODE_2)
        await(canberraActive)
        press(KeyEvent.KEYCODE_STAR)
        await(moreScreenFirstRow)

        composeRule.onNodeWithText("Canberra, Australian Capital Territory", substring = true).assertIsDisplayed()
        assertTrue("More must be for the highlighted row, not row 1", !matches("Wollongong", substring = true))

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(canberraId, activeId())
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Asserts *which* row the list has selected, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`.
     */
    private fun assertRowSelected(text: String) {
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    /** Deletes every saved place through the repository the app reads. */
    private fun removeAllLocations() {
        runBlocking { locations.observeAll().first().forEach { locations.delete(it.id) } }
    }
}
