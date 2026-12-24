package com.crowleysimon.weather.testing

import com.crowleysimon.weather.network.RadarMaps
import com.crowleysimon.weather.network.RadarSource
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.work.ForecastRefresher
import com.crowleysimon.weather.work.OpenMeteoRefresher
import com.crowleysimon.weather.work.RefreshResult
import com.crowleysimon.weather.work.RefreshScheduler
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred

class FakeRefresher(
    var result: Boolean = true,
) : ForecastRefresher {
    var refreshAllCalls = 0
    var lastRefreshedId: String? = null

    override suspend fun refreshAll(): RefreshResult {
        refreshAllCalls++
        return if (result) RefreshResult.SUCCESS else RefreshResult.TRANSIENT_FAILURE
    }

    override suspend fun refreshOne(locationId: String): RefreshResult {
        lastRefreshedId = locationId
        return if (result) RefreshResult.SUCCESS else RefreshResult.TRANSIENT_FAILURE
    }
}

/**
 * The Hilt graph's [ForecastRefresher]: the *real* [OpenMeteoRefresher] with a call
 * counter bolted on.
 *
 * The counter is what lets a flow test prove the Call key reached the refresh path
 * at all, and [forcedFailure] is how the "Update failed" banner gets exercised
 * without waiting on a real outage. Everything below the counter is production
 * code — real repositories, real Room, and, once a [ForecastTestServer] is
 * attached to [TestOpenMeteo], the real client over real HTTP.
 */
@Singleton
class TestRefresher @Inject constructor(
    private val delegate: OpenMeteoRefresher,
) : ForecastRefresher {
    var refreshAllCalls = 0
    var lastRefreshedId: String? = null
    var forcedFailure = false

    override suspend fun refreshAll(): RefreshResult {
        refreshAllCalls++
        return if (forcedFailure) RefreshResult.TRANSIENT_FAILURE else delegate.refreshAll()
    }

    override suspend fun refreshOne(locationId: String): RefreshResult {
        lastRefreshedId = locationId
        return if (forcedFailure) RefreshResult.TRANSIENT_FAILURE else delegate.refreshOne(locationId)
    }
}

/**
 * The graph's [TileSource]. Tiles resolve to nothing by default, so Radar stays in
 * its empty state unless a test opts in — but [clearCacheCalls] makes the Settings
 * "Clear tile cache" row a countable action, which is the only way to assert that a
 * *held* OK activates a row exactly once without the activation navigating away.
 *
 * [payload] is the opt-in: a test that wants Radar to reach its ready state sets a
 * tile body and every fetch resolves to it. The *URLs* are still recorded, which is
 * what makes a zoom assertion real — the radar layer's tile coordinates and the
 * provider's documented path are production code, and a fake that returned bytes
 * without a URL could not tell a correct request from a wrong one.
 */
@Singleton
class FakeTileSource @Inject constructor() : TileSource {
    var clearCacheCalls = 0
    val fetchedUrls: MutableList<String> = mutableListOf()

    /** Tile body returned for every fetch; null (the default) means "no tile". */
    @Volatile
    var payload: ByteArray? = null

    /**
     * When set, every fetch awaits it first — the in-flight seam that makes the
     * zoom spinner observable. Default null, so every existing test's fetch is
     * immediately answered exactly as before.
     */
    @Volatile
    var fetchGate: (suspend (String) -> Unit)? = null

    /**
     * URLs for which [fetch] answers null regardless of [payload] — the failed-step
     * seam. Default fails nothing, so every existing test is unaffected.
     */
    @Volatile
    var failWhen: (String) -> Boolean = { false }

    override suspend fun fetch(url: String): ByteArray? {
        fetchedUrls += url
        fetchGate?.invoke(url)
        if (failWhen(url)) return null
        return payload
    }

    override suspend fun clearCache() {
        clearCacheCalls++
    }
}

/**
 * The graph's [RadarSource]: the radar *metadata* boundary, with the same opt-in
 * shape as [TestOpenMeteo]'s server and for the same reason — Hilt replaces a module
 * once per test source set, so a test that needs a different answer has to ask for it
 * through a mutable seam rather than by installing a second module and disturbing its
 * neighbours.
 *
 * The default is deliberately the empty frame list the suite has always run with, so
 * every existing test still sees the "No radar frames" state until it says otherwise.
 */
@Singleton
class TestRadarSource @Inject constructor() : RadarSource {
    @Volatile
    var maps: RadarMaps = RadarMaps(host = "", pastFrames = emptyList())

    /** When set, [weatherMaps] throws it, which is how the error state is reached. */
    @Volatile
    var failure: Throwable? = null

    /**
     * When set, [weatherMaps] awaits it before answering — the in-flight seam that
     * makes the LOADING state observable. Default null, so every existing test sees
     * the instantaneous answer it always did.
     */
    @Volatile
    var gate: CompletableDeferred<Unit>? = null

    var calls = 0

    override suspend fun weatherMaps(): RadarMaps {
        calls++
        gate?.await()
        failure?.let { throw it }
        return maps
    }
}

class FakeScheduler : RefreshScheduler {
    val scheduledHours = mutableListOf<Int>()

    override fun schedule(intervalHours: Int) {
        scheduledHours += intervalHours
    }
}
