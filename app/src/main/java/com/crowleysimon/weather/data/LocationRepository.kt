package com.crowleysimon.weather.data

import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

@Singleton
class LocationRepository @Inject constructor(
    private val dao: LocationDao,
    private val forecastDao: ForecastDao,
    private val clock: Clock,
) {
    fun observeAll(): Flow<List<LocationEntity>> = dao.observeAll()

    /** The active saved location: the id match, else the first, else null. */
    fun observeActive(activeId: Flow<String?>): Flow<LocationEntity?> =
        combine(observeAll(), activeId) { all, id ->
            all.firstOrNull { it.id == id } ?: all.firstOrNull()
        }

    fun observe(id: String): Flow<LocationEntity?> = dao.observeById(id)

    suspend fun get(id: String): LocationEntity? = dao.get(id)?.takeIf { it.deletedAt == null }

    suspend fun allActive(): List<LocationEntity> = dao.all()

    suspend fun count(): Int = dao.count()

    /**
     * Saves a place, or returns the id of the saved place at the same coordinates.
     *
     * Open-Meteo returns one row per place, so searching a town that is already in
     * the list yields exactly the coordinates stored for it. Going through [add]
     * again would spend one of the nine slots on a second copy of that town;
     * matching the coordinates lets the caller activate the existing row instead.
     */
    suspend fun addOrGetExisting(result: GeoResult): String {
        dao.all().firstOrNull {
            it.latitude == result.latitude && it.longitude == result.longitude
        }?.let { return it.id }
        return add(result)
    }

    suspend fun add(result: GeoResult): String {
        val id = UUID.randomUUID().toString()
        val now = clock.millis()
        val order = (dao.all().maxOfOrNull { it.order } ?: -1) + 1
        dao.insert(
            LocationEntity(
                id = id,
                name = result.name,
                admin1 = result.admin1,
                latitude = result.latitude,
                longitude = result.longitude,
                timezone = result.timezone,
                order = order,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            ),
        )
        return id
    }

    /** Soft-deletes the location and hard-deletes its forecast rows (spec §5). */
    suspend fun delete(id: String) {
        dao.softDelete(id, clock.millis())
        forecastDao.deleteForecastFor(id)
    }
}
