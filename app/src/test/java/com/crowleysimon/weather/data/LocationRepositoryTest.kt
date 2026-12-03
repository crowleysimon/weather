package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationRepositoryTest {
    private lateinit var database: WeatherDatabase
    private lateinit var repository: LocationRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-21T09:45:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = LocationRepository(database.locationDao(), database.forecastDao(), clock)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun geo(name: String) = GeoResult(
        name = name,
        admin1 = "New South Wales",
        latitude = -34.42,
        longitude = 150.89,
        timezone = "Australia/Sydney",
    )

    @Test
    fun add_assigns_sequential_order_and_stamps_timestamps() = runTest {
        val first = repository.add(geo("Wollongong"))
        val second = repository.add(geo("Canberra"))
        val locations = repository.observeAll().first()
        assertEquals(listOf(first, second), locations.map { it.id })
        assertEquals(listOf(0, 1), locations.map { it.order })
        assertEquals(1789983900000L, locations[0].createdAt)
        assertEquals(1789983900000L, locations[0].updatedAt)
        assertTrue(locations[0].id.isNotBlank())
    }

    @Test
    fun delete_soft_deletes_and_wipes_forecast() = runTest {
        val id = repository.add(geo("Wollongong"))
        val other = repository.add(geo("Canberra"))
        val dao = database.forecastDao()
        dao.putCurrent(
            CurrentEntity(
                locationId = id, temperatureC = 9.7, apparentC = 6.0, humidityPct = 81,
                windKph = 19.3, windDirectionDeg = 85, precipMm = 0.0, weatherCode = 3,
                observedAt = 1L, updatedAt = 1L,
            ),
        )
        dao.putCurrent(
            CurrentEntity(
                locationId = other, temperatureC = 8.0, apparentC = 5.0, humidityPct = 70,
                windKph = 5.0, windDirectionDeg = 180, precipMm = 0.0, weatherCode = 1,
                observedAt = 1L, updatedAt = 1L,
            ),
        )

        repository.delete(id)

        assertNull(repository.get(id)) // soft-deleted rows are invisible through the repository
        assertTrue(repository.observeAll().first().none { it.id == id })
        assertEquals(1789983900000L, database.locationDao().get(id)?.deletedAt)
        assertNull(dao.observeCurrent(id).first())
        assertNotNull(dao.observeCurrent(other).first())
    }

    @Test
    fun observeActive_matches_id_and_falls_back_to_first() = runTest {
        val wollongong = repository.add(geo("Wollongong"))
        val canberra = repository.add(geo("Canberra"))
        val activeId = MutableStateFlow<String?>(null)
        val active = repository.observeActive(activeId)

        assertEquals("Wollongong", active.first()!!.name) // no id yet → first saved

        activeId.value = canberra
        assertEquals("Canberra", active.first()!!.name)

        activeId.value = "deleted-or-missing"
        assertEquals("Wollongong", active.first()!!.name)

        activeId.value = canberra
        repository.delete(canberra)
        assertEquals("Wollongong", active.first()!!.name) // deleted id → first saved
        assertEquals(wollongong, active.first()!!.id)
    }

    @Test
    fun count_and_all_active_exclude_deleted() = runTest {
        val id = repository.add(geo("Wollongong"))
        repository.add(geo("Canberra"))
        repository.delete(id)
        assertEquals(1, repository.count())
        assertEquals(listOf("Canberra"), repository.allActive().map { it.name })
    }
}
