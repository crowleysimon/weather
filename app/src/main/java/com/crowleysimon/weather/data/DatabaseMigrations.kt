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

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
