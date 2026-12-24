package com.crowleysimon.weather.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkManagerRefreshSchedulerTest {
    private lateinit var context: Context
    private lateinit var scheduler: WorkManagerRefreshScheduler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        scheduler = WorkManagerRefreshScheduler(context)
    }

    @Test
    fun schedules_a_unique_periodic_work_for_the_interval() {
        scheduler.schedule(3)

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()

        assertEquals(1, workInfos.size)
        assertEquals(3 * 60 * 60 * 1000L, workInfos[0].periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.CONNECTED, workInfos[0].constraints.requiredNetworkType)
    }

    @Test
    fun rescheduling_updates_the_same_unique_work() {
        scheduler.schedule(1)
        scheduler.schedule(6)

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.REFRESH_WORK_NAME)
            .get()

        assertEquals(1, workInfos.size)
        assertEquals(6 * 60 * 60 * 1000L, workInfos[0].periodicityInfo?.repeatIntervalMillis)
    }
}
