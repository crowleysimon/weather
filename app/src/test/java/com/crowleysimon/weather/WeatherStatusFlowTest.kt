package com.crowleysimon.weather

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.family.ui.status.FamilyStatusContract
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.status.WeatherStatusProvider
import com.crowleysimon.weather.status.WeatherStatusPublisher
import com.crowleysimon.weather.status.WeatherStatusSnapshot
import com.crowleysimon.weather.status.WeatherStatusSnapshotStore
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.testing.saveSampleAt
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end integration tests for the launcher-facing [WeatherStatusProvider] and
 * [WeatherStatusPublisher] through the real Hilt graph, Room, DataStore, and
 * hardware-key paths.
 *
 * `WeatherStatusProviderTest` exercises the provider and `publishCurrent()` in
 * isolation; these tests prove the real app wires them together — a Call-key refresh
 * publishes over real HTTP, a failed refresh leaves the last good snapshot intact,
 * and `observeAndPublish` tracks `#` cycling and deleting the last saved location.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class WeatherStatusFlowTest {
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

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    @Inject
    lateinit var clock: MutableTestClock

    @Inject
    lateinit var statusPublisher: WeatherStatusPublisher

    private lateinit var context: Context
    private lateinit var provider: WeatherStatusProvider
    private lateinit var server: ForecastTestServer
    private lateinit var publisherScope: CoroutineScope

    @Before
    fun setUp() {
        hiltRule.inject()
        clock.set(SAMPLE_SEED_INSTANT)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(WeatherStatusSnapshotStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        provider = Robolectric.setupContentProvider(
            WeatherStatusProvider::class.java,
            FamilyStatusContract.Weather.AUTHORITY,
        )
        server = ForecastTestServer()
        openMeteo.server = server
        publisherScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!, clock)
            settings.setActiveLocationId(id)
        }
        await("9.7°")
    }

    @After
    fun tearDown() {
        publisherScope.cancel()
        openMeteo.server = null
        server.close()
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 15_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun queryProvider(): WeatherStatusSnapshot? {
        val cursor = provider.query(
            FamilyStatusContract.Weather.CONTENT_URI,
            FamilyStatusContract.Weather.PROJECTION,
            null,
            null,
            null,
        )
        return cursor.use {
            if (!it.moveToFirst()) return@use null
            WeatherStatusSnapshot(
                text = it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.COL_TEXT)),
                tempLabel = it.getString(
                    it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_TEMP_LABEL),
                ),
                nextRainLabel = it.getString(
                    it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_NEXT_RAIN_LABEL),
                ),
                updatedAtMs = it.getLong(
                    it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_UPDATED_AT_MS),
                ),
            )
        }
    }

    private fun awaitStatus(predicate: (WeatherStatusSnapshot?) -> Boolean): WeatherStatusSnapshot? {
        var latest: WeatherStatusSnapshot? = null
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onRoot().assertExists()
            shadowOf(Looper.getMainLooper()).idle()
            latest = queryProvider()
            predicate(latest)
        }
        return latest
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun call_key_refresh_publishes_new_snapshot_to_status_provider_and_notifies_observer() {
        assertNull("provider starts empty before any publish", queryProvider())

        val notified = AtomicBoolean(false)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                notified.set(true)
            }
        }
        context.contentResolver.registerContentObserver(
            FamilyStatusContract.Weather.CONTENT_URI,
            true,
            observer,
        )

        try {
            server.enqueue(realForecastFixture())
            press(KeyEvent.KEYCODE_CALL)
            await("8.7°")

            val snapshot = awaitStatus { it?.tempLabel == "9°" }
            assertNotNull(snapshot)
            // Fixture is 8.7°C (rounds to 9°) with max 16% rain in remaining hours of
            // 2026-09-21 (< 30% threshold), so no rain suffix is appended.
            assertEquals("9°", snapshot!!.text)
            assertNull(snapshot.nextRainLabel)
            assertEquals(SAMPLE_SEED_INSTANT.toEpochMilli(), snapshot.updatedAtMs)
            // notifyChange runs right after the SharedPreferences write on Dispatchers.IO
            // and dispatches onChange onto the main looper, so await the callback.
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onRoot().assertExists()
                shadowOf(Looper.getMainLooper()).idle()
                notified.get()
            }
            assertTrue("ContentObserver must be notified when snapshot changes", notified.get())
        } finally {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    @Test
    fun failed_call_key_refresh_preserves_the_last_good_status_provider_snapshot() {
        server.enqueue(realForecastFixture())
        press(KeyEvent.KEYCODE_CALL)
        await("8.7°")
        val beforeFailure = awaitStatus { it?.tempLabel == "9°" }
        assertNotNull(beforeFailure)

        server.enqueueError(500)
        press(KeyEvent.KEYCODE_CALL)
        await("Update failed", substring = true)

        assertEquals(
            "a failed refresh must leave the last good launcher snapshot untouched",
            beforeFailure,
            queryProvider(),
        )
    }

    @Test
    fun reactive_publisher_follows_pound_cycling_and_clears_when_last_location_is_deleted() {
        runBlocking {
            val canberraId = locations.addCanberra()
            forecasts.saveSampleAt(locations.get(canberraId)!!, 21.3, clock)
        }
        // Start the same reactive pipeline WeatherApplication.onCreate starts in production.
        statusPublisher.observeAndPublish(publisherScope)

        val initial = awaitStatus { it?.tempLabel == "10°" }
        assertEquals("10° · Rain 21:00", initial?.text)

        // `#` cycles Home to Canberra (21.3°C -> rounds to 21°); the provider follows live.
        press(KeyEvent.KEYCODE_POUND)
        await("21.3°")
        val cycled = awaitStatus { it?.tempLabel == "21°" }
        assertEquals("21° · Rain 21:00", cycled?.text)

        // Delete Canberra via Locations -> More -> Delete -> Confirm: provider falls back to
        // Wollongong (10°).
        press(KeyEvent.KEYCODE_STAR)
        await("2 Canberra, Australian Capital Territory · Active")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Delete location?")
        composeRule.onNodeWithText("Delete").performClick()
        await("1 Wollongong, New South Wales · Active")

        val afterFirstDelete = awaitStatus { it?.tempLabel == "10°" }
        assertEquals("10° · Rain 21:00", afterFirstDelete?.text)

        // Highlight moved to the Add row when Canberra (index 1) was deleted; step back
        // up to Wollongong (index 0) and delete the final remaining location.
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Delete location?")
        composeRule.onNodeWithText("Delete").performClick()
        await("No saved locations")

        val cleared = awaitStatus { it == null }
        assertNull("deleting the last location must clear the status snapshot", cleared)
    }
}
