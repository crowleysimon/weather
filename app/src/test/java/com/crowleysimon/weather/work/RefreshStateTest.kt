package com.crowleysimon.weather.work

import com.crowleysimon.weather.testing.FakeRefresher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshStateTest {
    @Test
    fun refresh_location_fetches_that_row_and_reports_success() = runTest {
        val refresher = FakeRefresher(result = true)
        assertTrue(RefreshState(refresher).refreshLocation("id-1"))
        assertEquals("id-1", refresher.lastRefreshedId)
        assertEquals("must not refresh every location", 0, refresher.refreshAllCalls)
    }

    @Test
    fun failed_refresh_is_truthful_and_a_busy_location_is_queued() = runTest {
        val state = RefreshState(FakeRefresher(result = false))
        assertFalse(state.refreshLocation("id-1"))
        assertTrue(state.refreshFailed.value)
        assertFalse(state.isRefreshing.value)

        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val refresher = object : ForecastRefresher {
            override suspend fun refreshAll() = RefreshResult.SUCCESS
            override suspend fun refreshOne(locationId: String): RefreshResult {
                calls += locationId
                if (locationId == "a") gate.await()
                return RefreshResult.SUCCESS
            }
        }
        val queued = RefreshState(refresher)
        val first = async { queued.refreshLocation("a") }
        runCurrent()
        val second = async { queued.refreshLocation("b") }
        runCurrent()
        assertEquals(listOf("a"), calls)
        assertTrue(queued.isRefreshing.value)
        gate.complete(Unit)
        assertTrue(first.await())
        assertTrue(second.await())
        assertEquals(listOf("a", "b"), calls)
        assertFalse(queued.isRefreshing.value)
    }
}
