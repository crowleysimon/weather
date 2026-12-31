package com.crowleysimon.weather.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migration_from_1_to_3_adds_days_and_preserves_rows() {
        createVersion1()

        val database = Room.databaseBuilder(context, WeatherDatabase::class.java, DB_NAME)
            .addMigrations(DatabaseMigrations.MIGRATION_1_2, DatabaseMigrations.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals("Canberra", database.locationDao().get("loc-1")!!.name)

                val current = database.forecastDao().observeCurrent("loc-1").first()!!
                assertEquals(true, current.isDay) // Legacy migration preserves the old schema's default.
                assertEquals(9.7, current.temperatureC, 0.001)

                val hourly = database.forecastDao().observeHourly("loc-1", 0L).first()
                assertEquals(listOf(true, true), hourly.map { it.isDay })
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun migration_2_to_3_adds_nullable_semantics_and_preserves_existing_values() {
        createVersion1()
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("version 2 was already created")
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    DatabaseMigrations.MIGRATION_1_2.migrate(db)
                }
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase.close()
        val database = Room.databaseBuilder(context, WeatherDatabase::class.java, DB_NAME)
            .addMigrations(DatabaseMigrations.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals(3, database.openHelper.readableDatabase.version)
                assertEquals(true, database.forecastDao().observeCurrent(locationId).first()!!.isDay)
                val hourly = database.forecastDao().observeHourly(locationId, 0L).first()
                assertEquals(listOf(true, true), hourly.map { it.isDay })
                database.forecastDao().putHourly(listOf(hourly[0].copy(precipProbabilityPct = null, isDay = null)))
                val unknown = database.forecastDao().observeHourly(locationId, 0L).first().first()
                assertNull(unknown.precipProbabilityPct)
                assertNull(unknown.isDay)
                val daily = database.forecastDao().observeDaily(locationId).first()[0]
                assertEquals(29, daily.precipProbabilityMaxPct)
            }
        } finally {
            database.close()
        }
    }

    private fun createVersion1() {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        VERSION_1_SCHEMA.forEach(db::execSQL)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                        Unit
                },
            )
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        val db = helper.writableDatabase
        try {
            db.execSQL(
                "INSERT INTO locations (id, name, admin1, latitude, longitude, timezone, `order`, " +
                    "createdAt, updatedAt, deletedAt) VALUES ('loc-1', 'Canberra', 'ACT', " +
                    "-35.28, 149.13, 'Australia/Sydney', 0, 1000, 1000, NULL)",
            )
            db.execSQL(
                "INSERT INTO current_conditions (locationId, temperatureC, apparentC, humidityPct, " +
                    "windKph, windDirectionDeg, precipMm, weatherCode, observedAt, updatedAt) " +
                    "VALUES ('loc-1', 9.7, 6.0, 81, 19.3, 85, 0.0, 3, 1000, 1000)",
            )
            db.execSQL(
                "INSERT INTO hourly (locationId, startEpochMs, temperatureC, precipMm, " +
                    "precipProbabilityPct, weatherCode) VALUES " +
                    "('loc-1', 1000, 9.7, 0.1, 20, 51), ('loc-1', 2000, 9.0, 0.0, 10, 3)",
            )
            db.execSQL(
                "INSERT INTO daily (locationId, dateEpochMs, tempMinC, tempMaxC, precipMm, " +
                    "precipProbabilityMaxPct, weatherCode) " +
                    "VALUES ('loc-1', 1000, 8.2, 19.8, 0.2, 29, 51)",
            )
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB_NAME = "weather-migration-test.db"
        const val locationId = "loc-1"

        val VERSION_1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `locations` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`admin1` TEXT, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                "`timezone` TEXT NOT NULL, `order` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `current_conditions` (`locationId` TEXT NOT NULL, " +
                "`temperatureC` REAL NOT NULL, `apparentC` REAL NOT NULL, `humidityPct` INTEGER NOT NULL, " +
                "`windKph` REAL NOT NULL, `windDirectionDeg` INTEGER NOT NULL, `precipMm` REAL NOT NULL, " +
                "`weatherCode` INTEGER NOT NULL, `observedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`locationId`))",
            "CREATE TABLE IF NOT EXISTS `hourly` (`locationId` TEXT NOT NULL, `startEpochMs` INTEGER NOT NULL, " +
                "`temperatureC` REAL NOT NULL, `precipMm` REAL NOT NULL, `precipProbabilityPct` INTEGER NOT NULL, " +
                "`weatherCode` INTEGER NOT NULL, PRIMARY KEY(`locationId`, `startEpochMs`))",
            "CREATE TABLE IF NOT EXISTS `daily` (`locationId` TEXT NOT NULL, `dateEpochMs` INTEGER NOT NULL, " +
                "`tempMinC` REAL NOT NULL, `tempMaxC` REAL NOT NULL, `precipMm` REAL NOT NULL, " +
                "`precipProbabilityMaxPct` INTEGER NOT NULL, `weatherCode` INTEGER NOT NULL, " +
                "PRIMARY KEY(`locationId`, `dateEpochMs`))",
        )
    }
}
