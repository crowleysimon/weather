package com.crowleysimon.weather.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.crowleysimon.weather.testing.FakeRefresher
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RefreshWorkerTest {
    private lateinit var context: Context
    private lateinit var refresher: FakeRefresher

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        refresher = FakeRefresher()
    }

    private class FakeFactory(
        private val refresher: ForecastRefresher,
    ) : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? =
            if (workerClassName == RefreshWorker::class.java.name) {
                RefreshWorker(appContext, workerParameters, refresher)
            } else {
                null
            }
    }

    private fun buildWorker() = TestListenableWorkerBuilder<RefreshWorker>(context)
        .setWorkerFactory(FakeFactory(refresher))
        .build()

    @Test
    fun successful_refresh_is_success() = runTest {
        refresher.result = true
        assertEquals(ListenableWorker.Result.success(), buildWorker().doWork())
        assertEquals(1, refresher.refreshAllCalls)
    }

    @Test
    fun failed_refresh_is_retry() = runTest {
        refresher.result = false
        assertEquals(ListenableWorker.Result.retry(), buildWorker().doWork())
    }

    @Test
    fun throwing_refresh_is_retry_not_crash() = runTest {
        val throwing = object : ForecastRefresher {
            override suspend fun refreshAll(): RefreshResult = throw IOException("network down")
            override suspend fun refreshOne(locationId: String): RefreshResult = throw IOException("network down")
        }
        val worker = TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(FakeFactory(throwing))
            .build()
        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
    }
}
