package com.crowleysimon.weather.work

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.IoDispatcher
import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.NetworkRequestException
import com.crowleysimon.weather.status.WeatherStatusPublisher
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The retry decision belongs to the refresh pipeline, not to a transport boolean. */
enum class RefreshResult {
    SUCCESS,
    TRANSIENT_FAILURE,
    PERMANENT_FAILURE,
    ;

    val succeeded: Boolean get() = this == SUCCESS
}

interface ForecastRefresher {
    suspend fun refreshAll(): RefreshResult
    suspend fun refreshOne(locationId: String): RefreshResult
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

    /** All callers, including WorkManager and direct refresher users, share this order. */
    private val refreshMutex = Mutex()

    override suspend fun refreshAll(): RefreshResult = withContext(io) {
        refreshMutex.withLock {
            var result = RefreshResult.SUCCESS
            for (location in locations.allActive()) {
                result = result.merge(refreshLocation(location))
            }
            statusPublisher?.publishCurrent()
            result
        }
    }

    override suspend fun refreshOne(locationId: String): RefreshResult = withContext(io) {
        refreshMutex.withLock {
            val location = locations.get(locationId) ?: return@withLock RefreshResult.PERMANENT_FAILURE
            val result = refreshLocation(location)
            if (result.succeeded) statusPublisher?.publishCurrent()
            result
        }
    }

    private fun RefreshResult.merge(next: RefreshResult): RefreshResult = when {
        this == RefreshResult.PERMANENT_FAILURE || next == RefreshResult.PERMANENT_FAILURE ->
            RefreshResult.PERMANENT_FAILURE
        this == RefreshResult.TRANSIENT_FAILURE || next == RefreshResult.TRANSIENT_FAILURE ->
            RefreshResult.TRANSIENT_FAILURE
        else -> RefreshResult.SUCCESS
    }

    private suspend fun refreshLocation(location: LocationEntity): RefreshResult = try {
        val payload = source.forecast(location.latitude, location.longitude, location.timezone)
        forecasts.save(location, payload)
        RefreshResult.SUCCESS
    } catch (e: CancellationException) {
        throw e
    } catch (e: NetworkRequestException) {
        if (e.retryable) RefreshResult.TRANSIENT_FAILURE else RefreshResult.PERMANENT_FAILURE
    } catch (_: IOException) {
        RefreshResult.TRANSIENT_FAILURE
    } catch (_: Exception) {
        // Schema, timezone and validation failures are permanent; cached rows remain intact.
        RefreshResult.PERMANENT_FAILURE
    }
}
