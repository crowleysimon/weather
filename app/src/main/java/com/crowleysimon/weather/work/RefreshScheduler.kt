package com.crowleysimon.weather.work

/** Scheduling seam so screens/tests never touch WorkManager directly. */
interface RefreshScheduler {
    fun schedule(intervalHours: Int)
}
