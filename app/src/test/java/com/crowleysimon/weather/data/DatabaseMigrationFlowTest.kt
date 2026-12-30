package com.crowleysimon.weather.data

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.di.TestDatabaseBinding
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UP1: rows saved under the v1 schema survive the v1→v2 migration at app startup.
 *
 * `DatabaseMigrationsTest` migrates a v1 file at tier 3 (a hand-built `Room`), and the
 * app's real database is in-memory in every other test — so the path the user
 * actually takes, the production `Room.databaseBuilder` opening their v1 file with the
 * real migration and the real activity rendering what is left, had never been driven.
 * [TestDatabaseBinding] points the graph at the production named file; the test writes
 * a genuine v1 schema plus a location and a forecast row before the activity launches.
 * A migration that drops a column (or one that silently did nothing) fails Room's
 * post-migration schema check at startup, and the seeded rows never render.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class DatabaseMigrationFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val legacyDatabaseRule = TestRule { base, _ ->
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
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @After
    fun tearDown() {
        TestDatabaseBinding.useProductionFile = false
    }

    private fun await(text: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun rows_written_before_the_upgrade_survive_it_and_render() {
        // Both rows were written into the v1 file before Room opened it as v2: the
        // location proves the locations table survived, the reading proves the
        // forecast table did and that the migration's isDay column is present and
        // readable (a missing column fails Room's schema validation on open).
        await("Canberra, ACT")
        await("9.7°")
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
