package com.crowleysimon.weather.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.weather.di.TestSchedulerBinding
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The `RefreshScheduler` binding itself, resolved from the real Hilt graph.
 *
 * Every other tier-4 test injects the graph's [com.crowleysimon.weather.testing.FakeScheduler]
 * (`TestBindingsModule` replaces `BindingsModule` wholesale), and
 * `RefreshSchedulingFlowTest` builds `WorkManagerRefreshScheduler` by hand. So the
 * `BindingsModule.provideRefreshScheduler` join — the one line that decides the app
 * actually schedules background refresh through WorkManager — was never exercised:
 * a mis-wired binding would leave the app refreshing only when the user pressed Call,
 * with every screen green. This test puts the production scheduler back on the graph
 * ([TestSchedulerBinding]), resolves it through `@Inject`, and drives the resolved
 * instance so the assertion is about the app's real scheduling, not about a
 * hand-constructed object.
 *
 * It deliberately does not launch `MainActivity`: the activity's collector calls
 * `schedule()` during `onCreate`, which runs before `@Before` can initialise
 * WorkManager, so the production scheduler has to be driven from the test itself.
 *
 * The one thing this cannot show — that the platform honours the period on a real
 * device — is a WorkManager contract, not the app's, and stays on the device
 * checklist.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class RefreshSchedulerGraphTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var scheduler: RefreshScheduler

    private lateinit var context: Context

    init {
        // Dagger resolves the binding when the component is created, at
        // `hiltRule.inject()` below; the flag has to be set before that.
        TestSchedulerBinding.useProduction = true
    }

    @Before
    fun setUp() {
        hiltRule.inject()
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .build(),
        )
    }

    @After
    fun tearDown() {
        TestSchedulerBinding.useProduction = false
    }

    @Test
    fun the_graph_binds_the_production_scheduler_which_enqueues_unique_periodic_work() {
        assertTrue(
            "the graph must bind the production scheduler, was ${scheduler::class.java.name}",
            scheduler is WorkManagerRefreshScheduler,
        )

        scheduler.schedule(6)

        val workManager = WorkManager.getInstance(context)
        val first = workManager
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()
        assertEquals("one unique work item under the app's name", 1, first.size)
        assertNotNull("the scheduled work must be periodic", first.single().periodicityInfo)
        assertEquals(
            "the chosen interval must reach WorkManager",
            6 * 60 * 60 * 1000L,
            first.single().periodicityInfo!!.repeatIntervalMillis,
        )

        // Re-scheduling updates the same unique work rather than stacking a second.
        scheduler.schedule(3)
        val second = workManager
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()
        assertEquals("still one unique work item after re-scheduling", 1, second.size)
        assertEquals(3 * 60 * 60 * 1000L, second.single().periodicityInfo!!.repeatIntervalMillis)
    }
}
