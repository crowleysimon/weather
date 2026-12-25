package com.crowleysimon.weather.testing.robots.database

import android.content.Context
import androidx.compose.ui.test.onAllNodesWithText
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.di.TestDatabaseBinding
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Prepares the genuine v1 named database before MainActivity launches and opens it
 * through the production Room configuration. The activity rule must run after this.
 */
class LegacyWeatherDatabaseRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement =
        object : Statement() {
            override fun evaluate() {
                TestDatabaseBinding.useProductionFile = true
                val context = ApplicationProvider.getApplicationContext<Context>()
                context.deleteDatabase(WeatherDatabase.NAME)
                createVersion1(context)
                try {
                    base.evaluate()
                } finally {
                    TestDatabaseBinding.useProductionFile = false
                    context.deleteDatabase(WeatherDatabase.NAME)
                }
            }
        }

    fun resetProductionFileBinding() {
        TestDatabaseBinding.useProductionFile = false
    }

    private fun createVersion1(context: Context) {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(WeatherDatabase.NAME)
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
                    "precipProbabilityPct, weatherCode) VALUES ('loc-1', 1000, 9.7, 0.1, 20, 51)",
            )
            db.execSQL(
                "INSERT INTO daily (locationId, dateEpochMs, tempMinC, tempMaxC, precipMm, " +
                    "precipProbabilityMaxPct, weatherCode) VALUES ('loc-1', 1000, 8.2, 19.8, 0.2, 29, 51)",
            )
        } finally {
            db.close()
        }
    }

    private companion object {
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

/** The migrated location and current conditions rendered by the real activity. */
class DatabaseMigrationRobot : TestRule {
    private val activity = WeatherActivityRobot()

    override fun apply(base: Statement, description: Description): Statement =
        activity.composeRule.apply(base, description)

    fun awaitMigratedCanberra() {
        awaitText("Canberra, ACT")
        awaitText("9.7°")
    }

    private fun awaitText(text: String) {
        activity.waitUntil(timeoutMillis = 15_000) {
            activity.withCompose {
                onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }
}
