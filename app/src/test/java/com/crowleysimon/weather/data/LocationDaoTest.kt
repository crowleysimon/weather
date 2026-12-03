package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationDaoTest {
    private lateinit var database: WeatherDatabase
    private lateinit var dao: LocationDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        dao = database.locationDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun location(id: String, order: Int, createdAt: Long = 100L): LocationEntity =
        LocationEntity(
            id = id,
            name = "Place $id",
            admin1 = "New South Wales",
            latitude = -34.0 + order,
            longitude = 150.0,
            timezone = "Australia/Sydney",
            order = order,
            createdAt = createdAt,
            updatedAt = createdAt,
            deletedAt = null,
        )

    @Test
    fun observeAll_orders_by_order_field() = runTest {
        dao.insert(location("b", 1))
        dao.insert(location("a", 0))
        assertEquals(listOf("a", "b"), dao.observeAll().first().map { it.id })
    }

    @Test
    fun deleted_are_filtered_but_row_survives() = runTest {
        dao.insert(location("a", 0))
        dao.insert(location("gone", 1))
        dao.softDelete("gone", deletedAt = 999L)
        assertEquals(listOf("a"), dao.observeAll().first().map { it.id })
        assertEquals(listOf("a"), dao.all().map { it.id })
        assertEquals(1, dao.count())
        // the soft-deleted row is still physically present
        assertEquals(999L, dao.get("gone")?.deletedAt)
        assertEquals("Place gone", dao.get("gone")?.name)
    }

    @Test
    fun get_missing_returns_null() = runTest {
        assertNull(dao.get("nope"))
    }
}
