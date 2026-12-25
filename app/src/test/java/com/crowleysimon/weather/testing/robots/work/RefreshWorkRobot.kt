package com.crowleysimon.weather.testing.robots.work

import android.content.Context
import android.os.SystemClock
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.weather.work.RefreshWorker
import com.crowleysimon.weather.work.WorkManagerRefreshScheduler
import dagger.hilt.android.testing.HiltAndroidRule
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.fail
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** WorkManager's production configuration, including the graph's own worker factory. */
object TestRefreshWorkManager {
    fun initialize(context: Context, workerFactory: HiltWorkerFactory) {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(workerFactory)
                .build(),
        )
    }
}

/**
 * Initializes WorkManager before the activity rule. MainActivity's production scheduler
 * collector calls WorkManager during onCreate, so this ordering is load-bearing.
 */
class RefreshWorkManagerBeforeActivityRule(
    private val hiltRule: HiltAndroidRule,
    private val context: () -> Context,
    private val workerFactory: () -> HiltWorkerFactory,
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement =
        object : Statement() {
            override fun evaluate() {
                hiltRule.inject()
                TestRefreshWorkManager.initialize(context(), workerFactory())
                base.evaluate()
            }
        }
}

/** Real scheduler and WorkManager operations used by the refresh integration flows. */
class RefreshWorkRobot(
    private val context: Context,
    private val screen: RefreshScreenRobot,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun schedule(intervalHours: Int) {
        WorkManagerRefreshScheduler(context).schedule(intervalHours)
    }

    fun uniqueRefreshWork(): List<WorkInfo> = workManager
        .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
        .get()

    /** Polls the real unique-work record while still idling MainActivity's collector. */
    fun awaitUniqueRefreshWork(what: String, condition: (WorkInfo) -> Boolean): WorkInfo {
        val deadline = System.nanoTime() + 15_000_000_000L
        var last: List<WorkInfo> = emptyList()
        while (System.nanoTime() < deadline) {
            last = uniqueRefreshWork()
            val info = last.singleOrNull()
            if (info != null && condition(info)) return info
            screen.waitForIdle()
            Thread.sleep(10)
        }
        fail(
            "timed out waiting for $what under " +
                "'${WorkManagerRefreshScheduler.REFRESH_WORK_NAME}'; unique work was $last",
        )
        error("unreachable")
    }

    fun enqueueRefresh(): OneTimeWorkRequest {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        workManager.enqueue(request)
        return request
    }

    fun awaitFinished(id: UUID, what: String): WorkInfo {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            val info = workManager.getWorkInfoById(id).get()
            if (info != null && info.state.isFinished) return info
            screen.waitForIdle()
        }
        fail("timed out waiting for the refresh work to finish: $what")
        error("unreachable")
    }

    /** Result.retry has no terminal state, so its second attempt is the observable wait. */
    fun awaitRescheduled(id: UUID): WorkInfo {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            val info = workManager.getWorkInfoById(id).get()
            if (info != null && info.runAttemptCount > 0) return info
            screen.waitForIdle()
        }
        fail("timed out waiting for the failed refresh to be rescheduled")
        error("unreachable")
    }

    /** Removes a retrying request from the real queue before the next deterministic run. */
    fun stopRetrying(request: OneTimeWorkRequest) {
        workManager.cancelWorkById(request.id).result.get()
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (workManager.getWorkInfoById(request.id).get()?.state == WorkInfo.State.CANCELLED) return
            screen.waitForIdle()
        }
        fail("timed out cancelling the retrying refresh")
    }
}

/** Builds RefreshWorker through the same HiltWorkerFactory used by WorkManager. */
class RefreshWorkerRobot(
    private val context: Context,
    private val workerFactory: HiltWorkerFactory,
) {
    fun runWorker(): ListenableWorker.Result {
        var result: ListenableWorker.Result? = null
        runTest {
            val worker = TestListenableWorkerBuilder<RefreshWorker>(context)
                .setWorkerFactory(workerFactory)
                .build()
            result = worker.doWork()
        }
        return checkNotNull(result)
    }
}
