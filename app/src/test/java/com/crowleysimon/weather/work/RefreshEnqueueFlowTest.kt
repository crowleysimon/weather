package com.crowleysimon.weather.work

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.TestSchedulerBinding
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The join the other two scheduler tests cannot see: the real running activity's
 * collector, the graph's *production* [WorkManagerRefreshScheduler], and a real test
 * [WorkManager] — all in one path.
 *
 * `SettingsFlowTest` proves the activity calls *a* `RefreshScheduler` (its
 * `FakeScheduler`); `RefreshSchedulerGraphTest` proves the graph binds the production
 * one but deliberately never launches the activity; `RefreshSchedulingFlowTest`
 * builds the production scheduler by hand. So S06's two halves were each real but the
 * join was not: a Settings write that reached a scheduler whose production binding was
 * broken would have shipped with every one of those green. Here the graph is put back
 * on the production scheduler ([TestSchedulerBinding]), the activity cold-launches
 * into a test WorkManager initialised with the graph's own [HiltWorkerFactory], and
 * every assertion reads the real `WorkInfo` the app enqueued.
 *
 * WorkManager must be live *before* the activity launches: with the production
 * scheduler bound, `MainActivity.onCreate` collects the interval and calls
 * `WorkManager.getInstance` immediately, and the compose rule launches the activity
 * before `@Before`. Hence [workManagerRule] at order 1: inject, initialise
 * WorkManager, then let the compose rule launch.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RefreshEnqueueFlowTest {
    init {
        // Before the Hilt component is created, which happens in `workManagerRule`
        // below (and again when the activity launches).
        TestSchedulerBinding.useProduction = true
    }

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val workManagerRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                // Injection resolves the graph's own worker factory; the test
                // WorkManager then gets exactly the configuration production uses.
                hiltRule.inject()
                WorkManagerTestInitHelper.initializeTestWorkManager(
                    context,
                    Configuration.Builder()
                        .setMinimumLoggingLevel(android.util.Log.DEBUG)
                        .setExecutor(SynchronousExecutor())
                        .setWorkerFactory(workerFactory)
                        .build(),
                )
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var settings: SettingsStore

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    @Before
    fun setUp() {
        // One saved location, so Home numbers Settings as row 5.
        runBlocking { locations.addSample() }
        await("1 Today")
    }

    @After
    fun tearDown() {
        TestSchedulerBinding.useProduction = false
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    /**
     * Polls the real WorkManager until the app's one unique periodic request exists
     * and satisfies [condition] — the condition-based wait family §6 asks for, not a
     * settle-then-assert race. A tight loop idles the main looper (which is how the
     * activity's collector and the enqueue run under Robolectric) with a short real
     * sleep so DataStore's IO threads get time; the deadline is a real clock, not
     * Robolectric's pausable one.
     */
    private fun awaitUniqueRefreshWork(what: String, condition: (WorkInfo) -> Boolean): WorkInfo {
        val deadline = System.nanoTime() + 15_000_000_000L
        var last: List<WorkInfo> = emptyList()
        while (System.nanoTime() < deadline) {
            last = workManager
                .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
                .get()
            val info = last.singleOrNull()
            if (info != null && condition(info)) return info
            composeRule.waitForIdle()
            Thread.sleep(10)
        }
        fail(
            "timed out waiting for $what under " +
                "'${WorkManagerRefreshScheduler.REFRESH_WORK_NAME}'; unique work was $last",
        )
        error("unreachable")
    }

    private fun periodOf(hours: Int): Long = hours * 60L * 60L * 1000L

    // ------------------------------------------------------------------ tests

    /**
     * S05: a cold launch with an empty store schedules the 1 h default. The wait is
     * real — the unique work starts absent — and the assertion reads WorkManager's
     * own record, not a fake's field.
     */
    @Test
    fun cold_launch_schedules_the_default_interval() {
        val info = awaitUniqueRefreshWork("the cold-launch schedule") {
            it.periodicityInfo != null
        }

        assertEquals(periodOf(1), info.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(1, runBlocking { settings.refreshIntervalHours.first() })
    }

    /**
     * S06: the interval chosen on the Settings row reaches the real enqueue, with the
     * activity driving the key and the graph driving the schedule. The row write and
     * the schedule are one path: the assertion can only pass if the live activity
     * collected the store write and the production scheduler enqueued it.
     */
    @Test
    fun choosing_the_interval_reschedules_the_real_work() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("1 Refresh interval: 1 hour")

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("1 Refresh interval: 3 hours")
        val info = awaitUniqueRefreshWork("the 3 h schedule") {
            it.periodicityInfo?.repeatIntervalMillis == periodOf(3)
        }
        assertEquals(periodOf(3), info.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(3, runBlocking { settings.refreshIntervalHours.first() })
    }

    /**
     * W07: scheduling again updates the same unique item in place rather than
     * stacking a second, and the latest period is the one WorkManager holds.
     */
    @Test
    fun scheduling_again_updates_the_one_work_in_place() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await("1 Refresh interval: 1 hour")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        val first = awaitUniqueRefreshWork("the 3 h schedule") {
            it.periodicityInfo?.repeatIntervalMillis == periodOf(3)
        }

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        await("1 Refresh interval: 6 hours")
        val second = awaitUniqueRefreshWork("the updated 6 h schedule") {
            it.periodicityInfo?.repeatIntervalMillis == periodOf(6)
        }
        assertEquals(
            "the second schedule must update the one unique item in place",
            first.id,
            second.id,
        )
    }

    /** W08: the real enqueue's constraint, recorded so it cannot drift silently. */
    @Test
    fun the_scheduled_refresh_runs_on_any_connection() {
        val info = awaitUniqueRefreshWork("the cold-launch schedule") {
            it.periodicityInfo != null
        }

        assertEquals(
            "production schedules an unconstrained refresh (spec §8); this test records " +
                "that so wifi-only is never assumed to be a behaviour this app has",
            NetworkType.NOT_REQUIRED,
            info.constraints.requiredNetworkType,
        )
    }
}
