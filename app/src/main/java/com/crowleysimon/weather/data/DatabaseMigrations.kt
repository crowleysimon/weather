package com.crowleysimon.weather.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Hand-written migrations, one per version bump, matched to Room's generated schema
 * (guidelines §3). v1 is the baseline; a bump appends a migration plus a test in
 * `DatabaseMigrationsTest` that creates the old schema, migrates, and proves rows survive.
 */
object DatabaseMigrations {
    /** Adds Open-Meteo's `is_day` to current conditions and hourly rows (icons). */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `current_conditions` ADD COLUMN `isDay` INTEGER NOT NULL DEFAULT 1",
            )
            db.execSQL("ALTER TABLE `hourly` ADD COLUMN `isDay` INTEGER NOT NULL DEFAULT 1")
        }
    }

    /** Preserve semantic unknowns instead of mapping them to dry/daytime. */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE `current_conditions_new` (`locationId` TEXT NOT NULL, `temperatureC` REAL NOT NULL, " +
                    "`apparentC` REAL NOT NULL, `humidityPct` INTEGER NOT NULL, `windKph` REAL NOT NULL, " +
                    "`windDirectionDeg` INTEGER NOT NULL, `precipMm` REAL, `weatherCode` INTEGER NOT NULL, " +
                    "`observedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isDay` INTEGER DEFAULT 1, " +
                    "PRIMARY KEY(`locationId`))",
            )
            db.execSQL(
                "INSERT INTO `current_conditions_new` SELECT `locationId`, `temperatureC`, `apparentC`, " +
                    "`humidityPct`, `windKph`, `windDirectionDeg`, `precipMm`, `weatherCode`, `observedAt`, " +
                    "`updatedAt`, `isDay` FROM `current_conditions`",
            )
            db.execSQL("DROP TABLE `current_conditions`")
            db.execSQL("ALTER TABLE `current_conditions_new` RENAME TO `current_conditions`")
            db.execSQL(
                "CREATE TABLE `hourly_new` (`locationId` TEXT NOT NULL, `startEpochMs` INTEGER NOT NULL, " +
                    "`temperatureC` REAL NOT NULL, `precipMm` REAL, `precipProbabilityPct` INTEGER, " +
                    "`weatherCode` INTEGER NOT NULL, `isDay` INTEGER DEFAULT 1, " +
                    "PRIMARY KEY(`locationId`, `startEpochMs`))",
            )
            db.execSQL(
                "INSERT INTO `hourly_new` SELECT `locationId`, `startEpochMs`, `temperatureC`, `precipMm`, " +
                    "`precipProbabilityPct`, `weatherCode`, `isDay` FROM `hourly`",
            )
            db.execSQL("DROP TABLE `hourly`")
            db.execSQL("ALTER TABLE `hourly_new` RENAME TO `hourly`")
            db.execSQL(
                "CREATE TABLE `daily_new` (`locationId` TEXT NOT NULL, `dateEpochMs` INTEGER NOT NULL, " +
                    "`tempMinC` REAL NOT NULL, `tempMaxC` REAL NOT NULL, `precipMm` REAL, " +
                    "`precipProbabilityMaxPct` INTEGER, `weatherCode` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`locationId`, `dateEpochMs`))",
            )
            db.execSQL(
                "INSERT INTO `daily_new` SELECT `locationId`, `dateEpochMs`, `tempMinC`, `tempMaxC`, " +
                    "`precipMm`, `precipProbabilityMaxPct`, `weatherCode` FROM `daily`",
            )
            db.execSQL("DROP TABLE `daily`")
            db.execSQL("ALTER TABLE `daily_new` RENAME TO `daily`")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}
