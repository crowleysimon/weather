package com.crowleysimon.weather.work

import com.crowleysimon.weather.testing.FakeRefresher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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
        val state = RefreshState(refresher)

        assertTrue(state.refreshLocation("id-1"))

        assertEquals("id-1", refresher.lastRefreshedId)
        assertEquals("must not refresh every location", 0, refresher.refreshAllCalls)
        assertFalse(state.isRefreshing.value)
        assertFalse(state.refreshFailed.value)
    }

    @Test
    fun a_failed_refresh_location_lands_in_the_shared_failure_flag() = runTest {
        val state = RefreshState(FakeRefresher(result = false))

        assertFalse(state.refreshLocation("id-1"))

        assertTrue(state.refreshFailed.value)
        assertFalse(state.isRefreshing.value)
    }

    @Test
    fun a_refresh_location_while_one_runs_is_skipped_not_queued() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val refresher = object : ForecastRefresher {
            override suspend fun refreshAll(): Boolean = true
            override suspend fun refreshOne(locationId: String): Boolean {
                calls += locationId
                gate.await()
                return true
            }
        }
        val state = RefreshState(refresher)

        val inFlight = launch { state.refreshLocation("a") }
        runCurrent()
        val skipped = state.refreshLocation("b")
        assertEquals("no concurrent fetch", listOf("a"), calls)
        assertTrue("a skipped call reports the settled state", skipped)

        gate.complete(Unit)
        inFlight.join()
        assertFalse(state.isRefreshing.value)
    }
}
