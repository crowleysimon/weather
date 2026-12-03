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
 * ([WorkManagerRefreshScheduler.REFRESH_WORK_NAME]); failure maps to a retry with
 * WorkManager's exponential backoff.
 */
@HiltWorker
class RefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refresher: ForecastRefresher,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (refresher.refreshAll()) Result.success() else Result.retry()
    } catch (_: IOException) {
        Result.retry()
    }
}
