package com.crowleysimon.weather

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.LegacyDialogActivityRobot
import com.crowleysimon.weather.testing.robots.locationsflow.DialogKeysRobot
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.testing.saveSampleAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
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
 * N47 and N48: the delete dialog's keys, driven through the real activity.
 *
 * `LocationManagementFlowTest` runs the same flow but reaches the dialog's buttons
 * only by `performClick`, because `Activity.dispatchKeyEvent` cannot reach a dialog
 * *window* (there is no window-manager focus routing in the JVM harness;
 * guidelines §4). What reaches the dialog is the **non-`v2`** compose rule:
 * `performKeyInput` on a node inside the dialog delivers to the focused dialog
 * window, which the `v2` rule does not do (verified family-wide 2026-09-30, and by
 * `ConfirmDialogTest` here). This class is the one place that rule is used for an
 * activity-hosted test; it is deprecated, so the suppression below is deliberate,
 * and if `v2` ever becomes the only option this key path returns to device-only.
 *
 * What this proves that `ConfirmDialogTest` cannot: the dialog the *app* opens is
 * the dialog those keys navigate — the real Locations → More → Delete path, the
 * real Hilt graph, real Room behind the confirm. What stays device-owned is the
 * fall-through half of the Call contract (that Call does not reach the screen's
 * global refresh behind the modal); the JVM cannot observe the window that did not
 * receive an event.
 */
// `createAndroidComposeRule` (non-`v2`) is deprecated in favour of
// `junit4.v2.createAndroidComposeRule`, but the v2 rule is the one that does not
// deliver key input to the dialog's window (see the KDoc above), so the deprecation
// is knowingly accepted until v2 can route dialog keys.
@Suppress("DEPRECATION")
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class DialogKeysFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val dialogActivity = LegacyDialogActivityRobot()

    @get:Rule(order = 1)
    val composeRule = dialogActivity.composeRule

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var refresher: TestRefresher

    private val moreScreenFirstRow = "1 Set as active"
    private val dialogTitle = "Delete location?"

    private lateinit var flow: DialogKeysRobot

    private lateinit var wollongongId: String
    private lateinit var canberraId: String

    @Before
    fun setUp() {
        hiltRule.inject()
        flow = DialogKeysRobot(dialogActivity)
        runBlocking {
            wollongongId = locations.addSample()
            forecasts.saveSample(locations.get(wollongongId)!!)
            canberraId = locations.addCanberra()
            forecasts.saveSampleAt(locations.get(canberraId)!!, 21.3)
            settings.setActiveLocationId(wollongongId)
        }
        flow.await("9.7°")
    }

    // ---------------------------------------------------------------- helpers

    private fun savedNames(): List<String> =
        runBlocking { locations.observeAll().first().map { it.name } }

    private fun activeId(): String? = runBlocking { settings.activeLocationId.first() }

    // ------------------------------------------------------------------- N47

    /**
     * Cancel owns initial focus, Right moves to the confirm button, and OK there
     * runs the real deletion. The button callbacks are swapped in the mutation
     * proof, which makes the OK press dismiss instead — the assertion on the
     * database then fails, which is the point.
     */
    @Test
    fun cancel_holds_initial_focus_and_ok_on_confirm_deletes_through_the_real_dialog() {
        flow.openDeleteDialog()

        flow.assertCancelFocused()

        flow.pressRightOnCancel()
        flow.assertDeleteFocused()

        flow.pressCenterOnDelete()

        flow.await("1 Wollongong, New South Wales · Active")
        assertEquals(listOf("Wollongong"), savedNames())
    }

    /**
     * ...and Cancel is reachable with the D-pad too: Right then Left returns focus
     * to it, where OK dismisses and keeps the place.
     */
    @Test
    fun the_dpad_walks_back_to_cancel_where_ok_dismisses_without_deleting() {
        flow.openDeleteDialog()

        flow.pressRightOnCancel()
        flow.assertDeleteFocused()
        flow.pressLeftOnDelete()
        flow.assertCancelFocused()

        flow.pressCenterOnCancel()

        flow.await(moreScreenFirstRow)
        assertTrue("the dialog must be gone after Cancel", !flow.matches(dialogTitle))
        assertEquals(listOf("Wollongong", "Canberra"), savedNames())
    }

    // ------------------------------------------------------------------- N48

    /**
     * Call reaches the dialog and neither confirms nor dismisses it: the dialog is
     * still up and both places are still saved. Confirming on Call deletes Canberra
     * (mutation-proven); dismissing on Call closes the dialog — either fails here.
     *
     * Not asserted, and left to the device checklist: that Call did not fall through
     * to the screen's global refresh behind the modal. This probe only shows the
     * JVM-observable half.
     */
    @Test
    fun call_while_the_dialog_is_open_neither_confirms_nor_dismisses() {
        flow.openDeleteDialog()
        flow.assertCancelFocused()
        val refreshCallsBefore = refresher.refreshAllCalls

        flow.pressCallOnCancel()
        flow.waitForIdle()

        flow.assertTextDisplayed(dialogTitle)
        assertEquals(listOf("Wollongong", "Canberra"), savedNames())
        // Probe only, deliberately not asserted: the fall-through half of the Call
        // contract (Call not reaching the screen's global refresh behind the modal)
        // is device-owned; the JVM records what the harness did with the event.
        println("N48 PROBE: global refresh calls across the Call press = " + refresher.refreshAllCalls)
    }

    /**
     * The confirmation is a key surface of its own: it names its keys in the dialog,
     * and neither global shortcut may act on the screen underneath it. The dialog's
     * own contract is unchanged — Back cancels, and Right then OK still deletes.
     *
     * The `#` assertion is a negative wait: pump the main looper for a short window
     * so the old global route's Room read and DataStore write can land, then read the
     * stored id. When the modal owns the key there is nothing to land.
     */
    @Test
    fun delete_dialog_shows_its_own_legend_and_owns_the_global_keys() {
        flow.openDeleteDialog()

        flow.assertTextDisplayed("Left/Right Select")
        flow.assertTextDisplayed("OK Delete or Cancel")
        flow.assertTextDisplayed("Back Cancel")

        flow.pressPound()
        var active = activeId()
        val deadline = System.nanoTime() + 3_000_000_000L
        while ((active == null || active == wollongongId) && System.nanoTime() < deadline) {
            flow.waitForIdle()
            Thread.sleep(10)
            active = activeId()
        }
        assertEquals("# must not cycle the active location behind the dialog", wollongongId, active)

        flow.pressBackOnCancel()
        flow.awaitDialogDismissed()
        flow.assertTextDisplayed(moreScreenFirstRow)
        assertEquals(listOf("Wollongong", "Canberra"), savedNames())

        // Reopen the confirmation; Right moves to Delete and OK runs the real deletion.
        flow.clickDeleteRow()
        flow.await(dialogTitle)
        flow.assertCancelFocused()
        flow.pressRightOnCancel()
        flow.assertDeleteFocused()
        flow.pressCenterOnDelete()

        flow.await("1 Wollongong, New South Wales · Active")
        assertEquals(listOf("Wollongong"), savedNames())
    }
}
