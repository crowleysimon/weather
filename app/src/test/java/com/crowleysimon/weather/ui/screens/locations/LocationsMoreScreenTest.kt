package com.crowleysimon.weather.ui.screens.locations

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationDao
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.MainDispatcherRule
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.testSettingsStore
import com.crowleysimon.weather.ui.theme.WeatherTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationsMoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)
    private lateinit var database: WeatherDatabase
    private lateinit var locations: LocationRepository
    private lateinit var settings: SettingsStore
    private lateinit var viewModel: LocationsMoreViewModel
    private var closedCount = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        locations = LocationRepository(database.locationDao(), database.forecastDao(), clock)
        settings = testSettingsStore(context, scope)
        closedCount = 0
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        scope.cancel()
        database.close()
    }

    private fun add(name: String) = runBlocking {
        locations.add(GeoResult(name, "New South Wales", -34.42, 150.89, "Australia/Sydney"))
    }

    private fun setContent(locationId: String, repository: LocationRepository = locations) {
        viewModel = LocationsMoreViewModel(repository, settings)
        composeRule.setContent {
            WeatherTheme {
                ScreenHost {
                    LocationsMoreScreen(
                        locationId = locationId,
                        onClose = { closedCount++ },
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
        composeRule.onNodeWithText(text, substring = true).assertExists()
    }

    @Test
    fun set_as_active_writes_settings_and_closes() {
        val id = add("Wollongong")
        setContent(id)

        assertEventually("1 Set as active")
        composeRule.assertHintBarHidden()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) { closedCount == 1 }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            composeRule.onRoot().assertExists()
            runBlocking { settings.activeLocationId.first() == id }
        }
        assertEquals(id, runBlocking { settings.activeLocationId.first() })
        assertEquals(1, closedCount)
    }

    @Test
    fun delete_asks_for_confirmation_then_deletes() {
        val id = add("Wollongong")
        runBlocking { settings.setActiveLocationId(id) }
        setContent(id)

        assertEventually("2 Delete")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEventually("Delete location?")
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // A node query moves the main looper; a bare store read would never
            // let the write land (see LocationManagementFlowTest.awaitActiveId).
            composeRule.onRoot().assertExists()
            runBlocking { locations.observeAll().first().isEmpty() }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onRoot().assertExists()
            runBlocking { settings.activeLocationId.first() == null }
        }
        runBlocking {
            assertNull(locations.get(id))
            assertNull(settings.activeLocationId.first())
        }
    }

    /**
     * The screen has to name the location it is acting on, in the header and in the
     * confirmation a destructive press produces.
     *
     * `stateIn` *builds* a flow, so calling `observe()` from the composable built a new
     * one starting at `null` on every recomposition: the subtitle was blank and the
     * dialog read "Remove  and its forecast?" — a double space where the name belongs,
     * on the one prompt where being sure which place is about to go matters most. The
     * flow is a property now, so it is built once and its value is there to be shown.
     */
    @Test
    fun the_header_and_the_delete_dialog_name_the_location() {
        val id = add("Wollongong")
        setContent(id)

        assertEventually("Wollongong, New South Wales")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEventually("Remove Wollongong, New South Wales and its forecast?")
        composeRule.onNodeWithText("Remove Wollongong, New South Wales and its forecast?").assertIsDisplayed()
    }

    /**
     * The modal owns the decision, so the row behind its scrim must stop looking
     * selected: two rings at once make it unclear which OK will act on. Cancelling
     * returns the highlight to the row the screen had selected.
     */
    @Test
    fun opening_the_delete_dialog_clears_the_row_highlight_behind_it() {
        val id = add("Wollongong")
        setContent(id)

        assertEventually("2 Delete")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        selectedDeleteRow().assertIsSelected()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEventually("Delete location?")

        selectedDeleteRow().assertDoesNotExist()

        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Delete location?").assertDoesNotExist()
        selectedDeleteRow().assertIsSelected()
    }

    private fun selectedDeleteRow() = composeRule.onNode(
        isSelected() and hasAnyDescendant(hasText("2 Delete")),
        useUnmergedTree = true,
    )

    /**
     * The leak, which is the mechanism behind the missing name: the composable built a
     * fresh sharing coroutine on every recomposition, and each one had to go and read
     * the row again.
     *
     * This is the assertion that *fails* when the flow is built in the composable. The
     * two name assertions above cannot see it in this harness: the in-memory database
     * runs its queries inline, so a rebuilt flow is already carrying the row again by
     * the time the next frame is composed, and the blank subtitle never survives to be
     * observed. The subscription count does not depend on timing — it counts how many
     * times the screen asked the database for the row, which is one per rebuild.
     *
     * So the read is counted rather than the screen's output: [CountingLocationDao] is
     * the real DAO with `observeById` counted, and the repository over it is otherwise
     * the real one over the real database.
     */
    @Test
    fun the_location_flow_is_built_once_however_often_the_screen_recomposes() {
        val id = add("Wollongong")
        val dao = CountingLocationDao(database.locationDao())
        setContent(id, LocationRepository(dao, database.forecastDao(), clock))

        assertEventually("2 Delete")
        // Each arrow is a separate state change and so a separate recomposition; the
        // round trips leave the highlight where it started, on Delete.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        repeat(4) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithText("2 Delete").assertIsDisplayed()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEventually("Delete location?")
        composeRule.onNodeWithText("Cancel").performClick()
        assertEventually("2 Delete")

        assertEquals(
            "the screen must read the location once, not once per recomposition",
            1,
            dao.observeByIdCalls,
        )
    }

    /**
     * The real DAO with one call counted, so a rebuilt flow is visible as a number
     * rather than as a string that may or may not have been blank in time.
     */
    private class CountingLocationDao(private val delegate: LocationDao) : LocationDao by delegate {
        var observeByIdCalls = 0

        override fun observeById(id: String): Flow<LocationEntity?> {
            observeByIdCalls++
            return delegate.observeById(id)
        }
    }

    @Test
    fun cancelling_the_dialog_keeps_the_location() {
        val id = add("Wollongong")
        setContent(id)

        assertEventually("2 Delete")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEventually("Delete location?")

        composeRule.onNodeWithText("Cancel").performClick()

        runBlocking {
            assertEquals(listOf("Wollongong"), locations.observeAll().first().map { it.name })
        }
    }
}
