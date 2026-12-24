package com.crowleysimon.weather.work

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
 * Tier 5 for Weather: the background refresh worker, built by the graph's own
 * [HiltWorkerFactory], fetching over real HTTP and writing real Room while the real
 * `MainActivity` is on screen.
 *
 * The two existing worker tests cannot see any of that. `RefreshWorkerTest` builds
 * the worker with a hand-rolled `WorkerFactory` and a fake refresher, so it proves
 * the `Result` mapping and nothing else: a renamed constructor parameter, a dropped
 * `@HiltWorker`, or a missing assisted-injection binding would all pass it and fail
 * in the background after release, where no test runs. `WorkManagerRefreshSchedulerTest`
 * covers the enqueue half with a real WorkManager but never runs a worker.
 *
 * So the worker here is constructed the way WorkManager constructs it in production
 * — `TestListenableWorkerBuilder` plus the injected `HiltWorkerFactory` — which means
 * the real `OpenMeteoRefresher` is assembled by Hilt from the real repositories and
 * the real forecast client, and the only fake is the host: a `MockWebServer` on
 * localhost that `TestOpenMeteo` points the *production* `OpenMeteoClient` at.
 *
 * Every case asserts the consequence at the boundary a user would notice: the
 * numbers in the real Room database, and what the real Home screen renders from
 * them. A worker test that only checked `Result.success()` would pass against a
 * refresher that wrote nothing at all.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RefreshWorkerFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    private lateinit var context: Context
    private lateinit var server: ForecastTestServer

    @Before
    fun setUp() {
        hiltRule.inject()
        context = ApplicationProvider.getApplicationContext()
        server = ForecastTestServer()
        openMeteo.server = server
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        // The screen is up and showing the seeded reading, so every assertion after a
        // worker run is a change *from* something rather than from an empty screen.
        await("9.7°")
    }

    @After
    fun tearDown() {
        openMeteo.server = null
        server.close()
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun matches(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun runWorker(): ListenableWorker.Result {
        var result: ListenableWorker.Result? = null
        runTest {
            val worker = TestListenableWorkerBuilder<RefreshWorker>(context)
                .setWorkerFactory(workerFactory)
                .build()
            result = worker.doWork()
        }
        return checkNotNull(result)
    }

    /** The temperature Home is showing, read out of the real Room database. */
    private fun storedTemperature(id: String? = null): Double? = runBlocking {
        val locationId = id ?: locations.allActive().first().id
        forecasts.observeCurrent(locationId).first()?.temperatureC
    }

    // ------------------------------------------------------------------ happy

    /**
     * The whole chain in one test, and the reason this file exists: Hilt builds the
     * worker, the real client fetches a recorded Open-Meteo body, the real repository
     * writes real rows, and the real Home screen redraws with them.
     *
     * The recorded payload says 8.7 °C and the seed says 9.7 °C, so the screen
     * moving is proof the worker's own fetch landed — not a coincidence of seeding.
     */
    @Test
    fun the_graph_builds_the_worker_and_its_fetch_lands_in_room_and_on_screen() {
        server.enqueue(realForecastFixture())

        val result = runWorker()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(8.7, storedTemperature()!!, 0.001)
        await("8.7°")
        composeRule.onNodeWithText("Wollongong, New South Wales").assertIsDisplayed()
        composeRule.onNodeWithText("8.7°").assertIsDisplayed()
        composeRule.onNodeWithText("Overcast").assertIsDisplayed()
    }

    /**
     * Every active location, not just the first: `refreshAll` walks them all and the
     * worker is the periodic path, so a refresher that only did the head of the list
     * would still pass the single-location case.
     */
    @Test
    fun the_worker_refreshes_every_active_location() {
        runBlocking { locations.addCanberra() }
        val wollongongId = runBlocking { locations.allActive().first { it.name == "Wollongong" }.id }
        val canberraId = runBlocking { locations.allActive().first { it.name == "Canberra" }.id }
        server.enqueue(realForecastFixture())
        server.enqueue(realForecastFixture())

        val result = runWorker()

        assertEquals(ListenableWorker.Result.success(), result)
        // Two active locations, two forecast requests: the second is not skipped.
        assertEquals(2, server.requests.count { it.url.encodedPath == "/v1/forecast" })
        assertEquals(8.7, storedTemperature(wollongongId)!!, 0.001)
        assertEquals(8.7, storedTemperature(canberraId)!!, 0.001)
        await("8.7°")
    }

    // ------------------------------------------------------------ failure path

    /**
     * A fetch that fails is a `retry`, not a success and not a crash — WorkManager's
     * backoff is the only thing that will fix it, so claiming success would strand
     * the app on stale data until the next period elapses.
     *
     * The reading on screen must not change either: a failed background refresh is
     * invisible to the user unless it damages what they are looking at.
     */
    @Test
    fun a_failed_fetch_makes_the_worker_retry_and_leaves_the_last_good_reading_alone() {
        server.enqueueError()

        val result = runWorker()

        assertEquals(
            "a failed fetch must ask WorkManager for a retry",
            ListenableWorker.Result.retry(),
            result,
        )
        assertEquals(9.7, storedTemperature()!!, 0.001)
        assertTrue("the screen must keep the last good reading", matches("9.7°"))
    }

    /** A malformed body is permanent: retrying cannot repair its schema. */
    @Test
    fun a_malformed_payload_fails_permanently_without_a_crash() {
        server.enqueue("""{"generationtime_ms":0.1}""")

        val result = runWorker()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(9.7, storedTemperature()!!, 0.001)
    }

    /**
     * The recovery half, which is the reason the failure half matters: the retry
     * that WorkManager performs must actually be able to succeed, and the app must
     * show the recovered reading without any user action.
     */
    @Test
    fun a_retry_after_a_failure_recovers() {
        server.enqueueError()
        assertEquals(ListenableWorker.Result.retry(), runWorker())
        assertEquals(9.7, storedTemperature()!!, 0.001)

        server.enqueue(realForecastFixture())

        assertEquals(ListenableWorker.Result.success(), runWorker())
        assertEquals(8.7, storedTemperature()!!, 0.001)
        await("8.7°")
    }

    // ------------------------------------------------------------------ empty

    /**
     * Nothing saved, nothing to fetch: the run is a success with no request, so
     * WorkManager does not burn a retry on a graph that cannot produce work.
     */
    @Test
    fun a_run_with_no_saved_locations_succeeds_without_calling_the_api() {
        runBlocking { locations.delete(locations.allActive().single().id) }
        await("No saved location")
        val before = server.requests.size

        val result = runWorker()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals("an empty graph must not call the API", before, server.requests.size)
    }
}
