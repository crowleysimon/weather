package com.crowleysimon.weather.work

import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.TestSchedulerBinding
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.work.RefreshScreenRobot
import com.crowleysimon.weather.testing.robots.work.RefreshWorkManagerBeforeActivityRule
import com.crowleysimon.weather.testing.robots.work.RefreshWorkRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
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
    val workManagerRule = RefreshWorkManagerBeforeActivityRule(hiltRule, { context }) { workerFactory }

    @get:Rule(order = 2)
    val refreshScreen = RefreshScreenRobot()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var settings: SettingsStore

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val refreshWork: RefreshWorkRobot by lazy {
        RefreshWorkRobot(context, refreshScreen)
    }

    @Before
    fun setUp() {
        // One saved location, so Home numbers Settings as row 5.
        runBlocking { locations.addSample() }
        refreshScreen.awaitTodayRow()
    }

    @After
    fun tearDown() {
        TestSchedulerBinding.useProduction = false
    }

    // ---------------------------------------------------------------- helpers

    private fun periodOf(hours: Int): Long = hours * 60L * 60L * 1000L

    // ------------------------------------------------------------------ tests

    /**
     * S05: a cold launch with an empty store schedules the 1 h default. The wait is
     * real — the unique work starts absent — and the assertion reads WorkManager's
     * own record, not a fake's field.
     */
    @Test
    fun cold_launch_schedules_the_default_interval() {
        val info = refreshWork.awaitUniqueRefreshWork("the cold-launch schedule") {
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
        refreshScreen.openRefreshIntervalSettings()

        refreshScreen.increaseRefreshInterval()

        refreshScreen.awaitRefreshInterval(3)
        val info = refreshWork.awaitUniqueRefreshWork("the 3 h schedule") {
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
        refreshScreen.openRefreshIntervalSettings()
        refreshScreen.increaseRefreshInterval()
        val first = refreshWork.awaitUniqueRefreshWork("the 3 h schedule") {
            it.periodicityInfo?.repeatIntervalMillis == periodOf(3)
        }

        refreshScreen.increaseRefreshInterval()

        refreshScreen.awaitRefreshInterval(6)
        val second = refreshWork.awaitUniqueRefreshWork("the updated 6 h schedule") {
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
    fun the_scheduled_refresh_requires_a_connection() {
        val info = refreshWork.awaitUniqueRefreshWork("the cold-launch schedule") {
            it.periodicityInfo != null
        }

        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
    }
}
