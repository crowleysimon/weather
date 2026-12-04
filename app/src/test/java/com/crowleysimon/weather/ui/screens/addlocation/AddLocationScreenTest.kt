package com.crowleysimon.weather.ui.screens.addlocation

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.network.PlaceSearch
import com.crowleysimon.weather.testing.FakeRefresher
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.realManlyGeocodeFixture
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.theme.WeatherTheme
import com.crowleysimon.weather.work.RefreshState
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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

@RunWith(RobolectricTestRunner::class)
class AddLocationScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private var closedCount = 0
    private lateinit var viewModel: AddLocationViewModel

    private val results = listOf(
        GeoResult("Wollongong", "New South Wales", -34.424, 150.89345, "Australia/Sydney"),
        GeoResult("Wollongong city centre", "New South Wales", -34.4279, 150.89268, "Australia/Sydney"),
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        closedCount = 0
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) {
            viewModel.viewModelScope.cancel()
        }
        scope.cancel()
        database.close()
    }

    private fun setContent(
        controller: AppController,
        places: PlaceSearch = PlaceSearch { results },
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, scope)
        viewModel = AddLocationViewModel(
            places = places,
            locations = locations,
            settings = settings,
            refreshState = RefreshState(FakeRefresher()),
        ).apply { debounceMs = 0 }
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    AddLocationScreen(
                        onClose = { closedCount++ },
                        controller = controller,
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    private fun assertEventually(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText(text, substring = true))[0].assertExists()
    }

    @Test
    fun the_field_is_focused_on_entry_so_keypad_typing_works() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        // No touch: the IME gate must be active because the field owns focus.
        composeRule.waitUntil(timeoutMillis = 2_000) { !controller.hardwareShortcutsEnabled }
        assertFalse(controller.hardwareShortcutsEnabled)
    }

    @Test
    fun keypad_ok_saves_the_first_result_and_closes() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")
        composeRule.assertHintBarPinned("Results")

        // OK from the field saves the first result (no touch involved)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        assertEquals(
            listOf("Wollongong"),
            runBlocking { locations.observeAll().first().map { it.name } },
        )
    }

    @Test
    fun tapping_the_save_hint_saves_the_first_result_and_closes() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        // The bar's Save hint is the touch fallback for the same OK action.
        composeRule.onNodeWithText("Save").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        assertEquals(
            listOf("Wollongong"),
            runBlocking { locations.observeAll().first().map { it.name } },
        )
    }

    @Test
    fun a_result_already_in_the_saved_list_is_marked_saved() {
        runBlocking { locations.add(results[0]) }
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")

        assertEventually("Wollongong, New South Wales · Saved")
        composeRule.onAllNodesWithText(
            "Wollongong city centre, New South Wales · Wollongong · Saved",
        ).assertCountEquals(0)
    }

    @Test
    fun keypad_down_moves_to_results_and_ok_saves_the_selected_row() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        assertEquals(
            listOf("Wollongong city centre"),
            runBlocking { locations.observeAll().first().map { it.name } },
        )
    }

    /**
     * The numbers are D-pad shortcuts only once the results list owns focus. While
     * the field is focused the IME owns the digits, so a rendered "1 " promises an
     * action the keypad will not deliver. Down is the hand-off; the numbers must
     * come back with it, and OK must then save the first numbered row.
     */
    @Test
    fun result_numbers_are_hidden_while_the_field_owns_focus_and_restored_after_down() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        composeRule.onAllNodesWithText("1 Wollongong, New South Wales").assertCountEquals(0)
        composeRule.onAllNodesWithText(
            "2 Wollongong city centre, New South Wales · Wollongong",
        ).assertCountEquals(0)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNodeWithText("1 Wollongong, New South Wales").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        assertEquals(
            listOf("Wollongong"),
            runBlocking { locations.observeAll().first().map { it.name } },
        )
    }

    @Test
    fun label_for_uses_admin2_to_disambiguate_same_name_and_state() {
        ForecastTestServer().use { server ->
            server.enqueue(realManlyGeocodeFixture())
            val controller = AppController(Navigator(), cycleActiveLocation = { true })
            setContent(controller, places = server.client)

            composeRule.onNode(hasSetTextAction()).performTextInput("manly")

            assertEventually("Manly, Queensland · Isaac")
            assertEventually("Manly, Queensland · Brisbane")
        }
    }

    /**
     * The bar's promise follows the IME gate. While the field owns focus Back is
     * the IME's backspace (K18's handset case) and the screen stays up, so the bar
     * offers the non-obvious field actions (`▼ Results` and `Back Erase`). Once the
     * list owns focus there are no non-obvious shortcuts left and the bar hides.
     * The Up half of the round trip is asserted too, so "with the list" is pinned
     * to focus rather than to a one-way latch.
     */
    @Test
    fun the_bar_offers_results_while_the_field_owns_focus_and_hides_once_the_list_does() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")

        // Field focused: Results and Erase are offered, Close is not promised.
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Results").assertIsDisplayed()
        composeRule.onNodeWithText("Erase").assertIsDisplayed()
        composeRule.onAllNodesWithText("Close").assertCountEquals(0)

        // Down hands focus to the list: no non-obvious hints remain, so the dock hides.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.assertHintBarHidden()
        composeRule.onAllNodesWithText("Results").assertCountEquals(0)

        // Up returns to the field: Results is back.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithText("Results").assertIsDisplayed()

        // The hint's tap is the touch route to the same place Down goes.
        composeRule.onNodeWithText("Results").performClick()
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.assertHintBarHidden()
        composeRule.onAllNodesWithText("Results").assertCountEquals(0)
    }

    @Test
    fun leaving_the_screen_restores_hardware_shortcuts() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, scope)
        viewModel = AddLocationViewModel(
            places = PlaceSearch { results },
            locations = locations,
            settings = settings,
            refreshState = RefreshState(FakeRefresher()),
        ).apply { debounceMs = 0 }
        var show by mutableStateOf(true)
        composeRule.setContent {
            WeatherTheme {
                if (show) {
                    AddLocationScreen(
                        onClose = { closedCount++ },
                        controller = controller,
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 2_000) { !controller.hardwareShortcutsEnabled }

        show = false

        composeRule.waitUntil(timeoutMillis = 2_000) { controller.hardwareShortcutsEnabled }
        assertTrue(controller.hardwareShortcutsEnabled)
    }

    /**
     * The ViewModel is activity-scoped, so it outlives the screen. A later visit
     * must not inherit the previous visit's query and rows: OK would otherwise save
     * the old first result again and create a duplicate location.
     */
    @Test
    fun reopening_the_screen_starts_with_an_empty_query_and_no_results() {
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, scope)
        viewModel = AddLocationViewModel(
            places = PlaceSearch { results },
            locations = locations,
            settings = settings,
            refreshState = RefreshState(FakeRefresher()),
        ).apply { debounceMs = 0 }
        var show by mutableStateOf(true)
        composeRule.setContent {
            WeatherTheme {
                if (show) {
                    AddLocationScreen(
                        onClose = { closedCount++ },
                        controller = controller,
                        viewModel = viewModel,
                    )
                }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Wollongong, New South Wales")

        show = false
        composeRule.waitForIdle()
        show = true
        composeRule.waitForIdle()

        composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString(""),
            ),
        ).assertExists()
        composeRule.onNodeWithText("Search for an Australian place").assertIsDisplayed()
        composeRule.onAllNodesWithText("Wollongong, New South Wales").assertCountEquals(0)
    }

    @Test
    fun cap_refuses_to_save_at_nine_locations_and_ok_closes_back() {
        runBlocking {
            repeat(9) { i ->
                locations.add(GeoResult("Place $i", null, -34.0, 150.0, "Australia/Sydney"))
            }
        }
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Location limit reached (9)")
        assertEventually("Wollongong, New South Wales")
        composeRule.onNodeWithText("Save").assertDoesNotExist()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        assertEquals(9, runBlocking { locations.observeAll().first().size })
    }

    @Test
    fun search_error_shows_the_error_line() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = testSettingsStore(context, scope)
        viewModel = AddLocationViewModel(
            places = PlaceSearch { throw java.io.IOException("down") },
            locations = locations,
            settings = settings,
            refreshState = RefreshState(FakeRefresher()),
        ).apply { debounceMs = 0 }
        composeRule.setContent {
            WeatherTheme {
                AddLocationScreen(
                    onClose = { closedCount++ },
                    controller = AppController(Navigator(), cycleActiveLocation = { true }),
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")

        assertEventually("Search failed")
    }

    /**
     * 0004: with no rows a failure leaves OK inert and the Results hint pointing
     * at nothing, so a transient error used to cost a retype. The error state now
     * offers Retry in the hint bar, and OK reruns the same query: the gated second
     * response's rows must appear without touching the field.
     */
    @Test
    fun retry_reruns_the_failed_query_and_shows_the_second_response_without_retyping() {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val places = PlaceSearch { query ->
            calls++
            if (calls == 1) throw IOException("no network")
            gate.await()
            assertEquals("wollongong", query)
            results
        }
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller, places = places)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Search failed")
        composeRule.onNodeWithText("Retry").assertIsDisplayed()
        assertEquals(1, calls)

        // OK from the field is the action the bar names; the second request is
        // held at the gate until the test releases its response.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals("OK must rerun the failed query", 2, calls)

        gate.complete(Unit)

        assertEventually("Wollongong, New South Wales")
        assertEquals("Retry must not save or close the screen", 0, closedCount)
    }

    /**
     * A soft T9 keyboard consumes the field's OK and sends its own editor action
     * instead (0010/0019/0020), so the advertised Retry must hang off that action
     * too: the IME's Search must rerun the query, not edit it or do nothing.
     */
    @Test
    fun ime_search_action_reruns_the_failed_query() {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val places = PlaceSearch { query ->
            calls++
            if (calls == 1) throw IOException("no network")
            gate.await()
            assertEquals("wollongong", query)
            results
        }
        val controller = AppController(Navigator(), cycleActiveLocation = { true })
        setContent(controller, places = places)

        composeRule.onNode(hasSetTextAction()).performTextInput("wollongong")
        assertEventually("Search failed")
        assertEquals(1, calls)

        composeRule.onNode(hasSetTextAction()).performImeAction()
        assertEquals("the IME editor action must rerun the failed query", 2, calls)

        gate.complete(Unit)

        assertEventually("Wollongong, New South Wales")
        assertEquals("Retry must not save or close the screen", 0, closedCount)
    }
}
