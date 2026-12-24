package com.crowleysimon.weather.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RefreshWorkerRetryCapTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun permanent_failure_does_not_retry_and_transient_failures_have_a_cap() = runTest {
        var result = RefreshResult.PERMANENT_FAILURE
        val refresher = object : ForecastRefresher {
            override suspend fun refreshAll() = result
            override suspend fun refreshOne(locationId: String) = result
        }
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                RefreshWorker(appContext, workerParameters, refresher)
        }
        assertEquals(ListenableWorker.Result.failure(), TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(factory).build().doWork())
        assertEquals(ListenableWorker.Result.failure(), TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(factory).setRunAttemptCount(RefreshWorker.MAX_RETRY_ATTEMPTS + 100).build().doWork())

        result = RefreshResult.TRANSIENT_FAILURE
        assertEquals(ListenableWorker.Result.retry(), TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(factory).build().doWork())
        assertEquals(ListenableWorker.Result.failure(), TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(factory).setRunAttemptCount(RefreshWorker.MAX_RETRY_ATTEMPTS).build().doWork())
    }
}
