package com.crowleysimon.weather.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException

/**
 * The periodic background refresh. One unique work per app
 * ([WorkManagerRefreshScheduler.REFRESH_WORK_NAME]); only transient failures retry,
 * with exponential backoff and a bounded attempt count.
 */
@HiltWorker
class RefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refresher: ForecastRefresher,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        when (refresher.refreshAll()) {
            RefreshResult.SUCCESS -> Result.success()
            RefreshResult.PERMANENT_FAILURE -> Result.failure()
            RefreshResult.TRANSIENT_FAILURE -> if (runAttemptCount >= MAX_RETRY_ATTEMPTS) {
                Result.failure()
            } else {
                Result.retry()
            }
        }
    } catch (_: IOException) {
        if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
    }

    companion object {
        internal const val MAX_RETRY_ATTEMPTS = 4
    }
}
