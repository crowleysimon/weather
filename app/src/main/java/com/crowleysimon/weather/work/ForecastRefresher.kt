package com.crowleysimon.weather.work

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.IoDispatcher
import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.status.WeatherStatusPublisher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Shared refresh path: WorkManager, the Call key, and manual refreshes all use this. */
interface ForecastRefresher {
    /** Refreshes every active location; true only when all of them succeeded. */
    suspend fun refreshAll(): Boolean

    /** Refreshes one location; false when it is missing or the fetch failed. */
    suspend fun refreshOne(locationId: String): Boolean
}

@Singleton
class OpenMeteoRefresher : ForecastRefresher {
    private val locations: LocationRepository
    private val forecasts: ForecastRepository
    private val source: ForecastSource
    private val io: CoroutineDispatcher
    private val statusPublisher: WeatherStatusPublisher?

    @Inject
    constructor(
        locations: LocationRepository,
        forecasts: ForecastRepository,
        source: ForecastSource,
        @IoDispatcher io: CoroutineDispatcher,
        statusPublisher: WeatherStatusPublisher,
    ) {
        this.locations = locations
        this.forecasts = forecasts
        this.source = source
        this.io = io
        this.statusPublisher = statusPublisher
    }

    internal constructor(
        locations: LocationRepository,
        forecasts: ForecastRepository,
        source: ForecastSource,
        io: CoroutineDispatcher,
    ) {
        this.locations = locations
        this.forecasts = forecasts
        this.source = source
        this.io = io
        this.statusPublisher = null
    }

    override suspend fun refreshAll(): Boolean = withContext(io) {
        var allSucceeded = true
        // Sequential on purpose: ≤ 9 tiny payloads, and a burst is unkind to a
        // slow radio (spec §8).
        for (location in locations.allActive()) {
            if (!refreshLocation(location)) allSucceeded = false
        }
        statusPublisher?.publishCurrent()
        allSucceeded
    }

    override suspend fun refreshOne(locationId: String): Boolean = withContext(io) {
        val location = locations.get(locationId) ?: return@withContext false
        val succeeded = refreshLocation(location)
        if (succeeded) {
            statusPublisher?.publishCurrent()
        }
        succeeded
    }

    private suspend fun refreshLocation(location: LocationEntity): Boolean = try {
        val payload = source.forecast(location.latitude, location.longitude, location.timezone)
        forecasts.save(location, payload)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // A refresh must degrade to "failed", never crash the caller: malformed
        // payloads (short arrays) and transport errors alike land here.
        false
    }
}
