package com.crowleysimon.weather

import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = WeatherApplication::class)
class ApplicationSmokeTest {
    @Test
    fun applicationIsHiltWorkProvider() {
        val app = ApplicationProvider.getApplicationContext<WeatherApplication>()
        assertTrue(app is Configuration.Provider)
    }

    /**
     * The configuration the platform reads on a cold start must carry the graph's own
     * worker factory. The type check above compiles even when the configuration builds
     * a factory-less request; WorkManager only builds a worker through the factory it
     * is handed, so a factory-less configuration would leave the scheduled refresh
     * unable to construct `RefreshWorker` at runtime. This asserts the graph's exact
     * instance is the one on the configuration.
     */
    @Test
    fun workManagerConfiguration_carries_the_graphs_worker_factory() {
        val app = ApplicationProvider.getApplicationContext<WeatherApplication>()

        val configuration = app.workManagerConfiguration

        assertTrue(
            "the configuration must carry the graph's HiltWorkerFactory, " +
                "was ${configuration.workerFactory}",
            configuration.workerFactory is HiltWorkerFactory,
        )
        assertSame(
            "the worker factory on the configuration must be the one Hilt injected",
            app.workerFactory,
            configuration.workerFactory,
        )
    }
}
