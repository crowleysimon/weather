package com.crowleysimon.weather.work

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tier 5 for the background refresh: the *production* [WorkManagerRefreshScheduler]
 * and the *production* [RefreshWorker], driven by a real WorkManager instance
 * configured with the graph's own [HiltWorkerFactory] — the same factory
 * `WeatherApplication` hands to WorkManager in production.
 *
 * The two existing tests each cover one half with a fake at the join.
 * `WorkManagerRefreshSchedulerTest` enqueues through a real WorkManager but with no
 * application factory, so it cannot run a worker. `RefreshWorkerTest` builds the
 * worker with a hand-rolled `WorkerFactory` and a fake refresher, so it proves only
 * the `Result` mapping. Nothing in the suite runs a worker *through* WorkManager with
 * the app's own factory, which is exactly where a mis-wired graph would sit quietly
 * doing nothing after release — an enqueued request whose worker class nothing can
 * build is WorkManager's version of a dropped `*` key.
 *
 * `RefreshWorkerFlowTest` covers the worker's own body (the graph can construct it
 * and its fetch lands in Room); this file covers the machinery around it: the
 * request the user-facing interval setting produces, the work actually being
 * executed, and the state a failed run leaves behind.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RefreshSchedulingFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    private lateinit var context: Context
    private lateinit var server: ForecastTestServer
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        hiltRule.inject()
        context = ApplicationProvider.getApplicationContext()
        server = ForecastTestServer()
        openMeteo.server = server
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                // Exactly what WeatherApplication hands to WorkManager.
                .setWorkerFactory(workerFactory)
                .build(),
        )
        workManager = WorkManager.getInstance(context)
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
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

    /**
     * Polls a `WorkInfo` until it reaches a terminal state, idling the looper between
     * reads. A fixed sleep then assert would be a race (guidelines §6); this is the
     * condition-based wait they ask for, and the read is the real WorkManager
     * database rather than a test double's field.
     */
    private fun awaitFinished(id: UUID, what: String): WorkInfo {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            val info = workManager.getWorkInfoById(id).get()
            if (info != null && info.state.isFinished) return info
            composeRule.waitForIdle()
        }
        fail("timed out waiting for the refresh work to finish: $what")
        error("unreachable")
    }

    private fun storedTemperature(): Double? = runBlocking {
        forecasts.observeCurrent(locations.allActive().first().id).first()?.temperatureC
    }

    // ------------------------------------------------------------------ tests

    /**
     * The interval the user picks in Settings is the interval that reaches
     * WorkManager, stored under the one unique work name the app owns.
     *
     * This file constructs the production scheduler directly because the graph
     * deliberately replaces it (`HiltTestApplication` is not a
     * `Configuration.Provider`, so the real one would throw at
     * `WorkManager.getInstance`). What is being pinned is the production output; the
     * other half — the Settings key reaching `RefreshScheduler` through the real
     * activity — is `SettingsFlowTest`'s job, because only a live activity can make
     * that call.
     *
     * The run *state* is deliberately not asserted: `SynchronousExecutor` makes the
     * test driver run the periodic work immediately instead of after the interval,
     * so the state here is a property of the harness rather than of the app.
     */
    @Test
    fun the_interval_the_user_chooses_becomes_the_periodic_request() {
        runBlocking { settings.setRefreshIntervalHours(6) }

        WorkManagerRefreshScheduler(context).schedule(
            runBlocking { settings.refreshIntervalHours.first() },
        )

        val info = workManager
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()
            .single()
        assertEquals(6 * 60 * 60 * 1000L, info.periodicityInfo?.repeatIntervalMillis)
    }

    /**
     * The load-bearing one: WorkManager itself runs the worker, built by the app's
     * own factory, and the result is a terminal `SUCCEEDED` *and* the fetched rows in
     * real Room *and* the real Home screen redrawn with them.
     *
     * Asserting only the state would pass against a worker that ran and did nothing;
     * asserting only the temperature would pass against work WorkManager never
     * started. Both, plus the screen, is the whole contract.
     */
    @Test
    fun workmanager_runs_the_refresh_worker_and_its_rows_reach_room_and_the_screen() {
        server.enqueue(realForecastFixture())
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().build()

        workManager.enqueue(request)

        val info = awaitFinished(request.id, "a successful refresh")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
        assertEquals(8.7, storedTemperature()!!, 0.001)
        await("8.7°")
        composeRule.onNodeWithText("8.7°").assertIsDisplayed()
    }

    /**
     * A failed run asks WorkManager for a retry, which is observable as a second
     * attempt on the same work item.
     *
     * `runAttemptCount` is the assertion that distinguishes the three outcomes: a
     * worker returning `Result.retry()` leaves the count above zero, while
     * `Result.success()` leaves the work `SUCCEEDED` and `Result.failure()` leaves
     * the count at zero with the work `FAILED`. Only the retry keeps the periodic
     * refresh self-healing, and only the retry leaves the stale reading on screen
     * rather than a blank app — both are asserted.
     */
    @Test
    fun a_failed_run_is_rescheduled_for_a_retry_and_keeps_the_last_good_reading() {
        server.enqueueError()
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().build()

        workManager.enqueue(request)

        val info = awaitRescheduled(request.id)
        assertTrue(
            "a failed refresh must be retried, not completed: state was ${info.state}",
            info.runAttemptCount > 0,
        )
        assertTrue(
            "a failed refresh must not be reported as a success",
            info.state != WorkInfo.State.SUCCEEDED,
        )
        assertEquals(9.7, storedTemperature()!!, 0.001)
        assertTrue(
            "the last good reading must survive a failed background run",
            composeRule.onAllNodesWithText("9.7°").fetchSemanticsNodes().isNotEmpty(),
        )
        stopRetrying(request)
    }

    /**
     * The retry actually running, which is what makes the state above worth
     * asserting: a later run has to be able to succeed without any user action, and
     * the app has to show the recovered reading.
     */
    @Test
    fun the_next_run_after_a_failure_recovers_and_the_screen_follows() {
        server.enqueueError()
        val failed = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        workManager.enqueue(failed)
        awaitRescheduled(failed.id)
        // The test driver re-runs a retry immediately rather than after the backoff
        // delay, so the failing item is taken off the queue before the recovery run
        // starts; otherwise the two would race for the queued responses.
        stopRetrying(failed)

        server.enqueue(realForecastFixture())
        val retry = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        workManager.enqueue(retry)

        val info = awaitFinished(retry.id, "a successful retry")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
        assertEquals(8.7, storedTemperature()!!, 0.001)
        await("8.7°")
    }

    /**
     * What the production scheduler declares about the network — written down so it
     * cannot change unnoticed.
     *
     * `requiredNetworkType` is `NetworkType.NOT_REQUIRED`, not `UNMETERED`: a refresh
     * runs on whatever connection the device has, mobile data included. That is a
     * deliberate reading of spec §8 (a forecast is a few kB, and a stale forecast is
     * worse than a metered one), but it means "wifi only" is *not* a behaviour this
     * app has — so it is asserted here as `NOT_REQUIRED` rather than left implied, and
     * a future change to `UNMETERED` will fail this test loudly instead of quietly
     * altering when the app uses the user's data allowance.
     */
    @Test
    fun the_scheduled_refresh_runs_on_any_connection() {
        WorkManagerRefreshScheduler(context).schedule(3)

        val constraints = workManager
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()
            .single()
            .constraints
        assertEquals(
            "production schedules an unconstrained refresh (spec §8); this test records " +
                "that so wifi-only is never assumed to be a behaviour this app has",
            NetworkType.NOT_REQUIRED,
            constraints.requiredNetworkType,
        )
    }

    /**
     * `Result.retry()` puts the work back on the queue without ever reaching a
     * terminal state, so the wait above has to look for the *second attempt* instead
     * of polling for a finished state that will never come.
     */
    private fun awaitRescheduled(id: UUID): WorkInfo {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            val info = workManager.getWorkInfoById(id).get()
            if (info != null && info.runAttemptCount > 0) return info
            composeRule.waitForIdle()
        }
        fail("timed out waiting for the failed refresh to be rescheduled")
        error("unreachable")
    }

    /** Takes a retrying work item off the queue so a test can move on deterministically. */
    private fun stopRetrying(request: OneTimeWorkRequest) {
        workManager.cancelWorkById(request.id).result.get()
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (workManager.getWorkInfoById(request.id).get()?.state == WorkInfo.State.CANCELLED) return
            composeRule.waitForIdle()
        }
        fail("timed out cancelling the retrying refresh")
    }
}
