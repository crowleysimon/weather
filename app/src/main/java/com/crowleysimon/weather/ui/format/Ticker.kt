package com.crowleysimon.weather.ui.format

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal fun nowTicker(now: () -> Long, intervalMs: Long): Flow<Long> = flow {
    while (true) {
        emit(now())
        delay(intervalMs)
    }
}
