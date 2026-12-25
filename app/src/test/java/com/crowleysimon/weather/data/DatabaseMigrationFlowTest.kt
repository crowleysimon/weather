package com.crowleysimon.weather.data

import com.crowleysimon.weather.testing.robots.database.DatabaseMigrationRobot
import com.crowleysimon.weather.testing.robots.database.LegacyWeatherDatabaseRule
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UP1: rows saved under the v1 schema survive the v1→v2 migration at app startup.
 *
 * `DatabaseMigrationsTest` migrates a v1 file at tier 3 (a hand-built `Room`), and the
 * app's real database is in-memory in every other test — so the path the user
 * actually takes, the production `Room.databaseBuilder` opening their v1 file with the
 * real migration and the real activity rendering what is left, had never been driven.
 * `TestDatabaseBinding` points the graph at the production named file; the test writes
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
    val legacyDatabaseRule = LegacyWeatherDatabaseRule()

    @get:Rule(order = 2)
    val migrationScreen = DatabaseMigrationRobot()

    @After
    fun tearDown() {
        legacyDatabaseRule.resetProductionFileBinding()
    }

    @Test
    fun rows_written_before_the_upgrade_survive_it_and_render() {
        // Both rows were written into the v1 file before Room opened it as v2: the
        // location proves the locations table survived, the reading proves the
        // forecast table did and that the migration's isDay column is present and
        // readable (a missing column fails Room's schema validation on open).
        migrationScreen.awaitMigratedCanberra()
    }
}
