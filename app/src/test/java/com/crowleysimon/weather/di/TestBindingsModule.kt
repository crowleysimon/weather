package com.crowleysimon.weather.di

import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.PlaceSearch
import com.crowleysimon.weather.network.RadarSource
import com.crowleysimon.weather.network.TileFetcher
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.testing.FakeScheduler
import com.crowleysimon.weather.testing.FakeTileSource
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.TestRadarSource
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.work.ForecastRefresher
import com.crowleysimon.weather.work.RefreshScheduler
import com.crowleysimon.weather.work.WorkManagerRefreshScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/**
 * Replaces [BindingsModule] wholesale, as production declares it, so the graph under
 * test is the production graph minus the radar socket and, by default, the scheduler.
 * [TestSchedulerBinding] can put the production scheduler back for one test.
 *
 * What stays real: the Hilt wiring itself, the real `OpenMeteoRefresher` (see
 * [TestRefresher]), the real repositories, the real Room database. The forecast and
 * place-search boundaries are [TestOpenMeteo], which delegates to the real
 * `OpenMeteoClient` over a `MockWebServer` as soon as a test attaches one and
 * answers offline otherwise, and the radar metadata boundary is [TestRadarSource],
 * which answers with no frames unless a test asks for some. Only the tile *bytes*
 * and the WorkManager scheduler are faked: neither says anything about whether the
 * app is wired correctly, and `HiltTestApplication` is not a `Configuration.Provider`,
 * so a real `WorkManager.getInstance()` would throw on launch.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [BindingsModule::class])
object TestBindingsModule {
    @Provides
    @Singleton
    fun provideForecastSource(openMeteo: TestOpenMeteo): ForecastSource = openMeteo

    @Provides
    @Singleton
    fun providePlaceSearch(openMeteo: TestOpenMeteo): PlaceSearch = openMeteo

    @Provides
    @Singleton
    fun provideForecastRefresher(refresher: TestRefresher): ForecastRefresher = refresher

    @Provides
    @Singleton
    fun provideRadarSource(source: TestRadarSource): RadarSource = source

    @Provides
    @Singleton
    fun provideTileSource(
        production: TileFetcher,
        fake: FakeTileSource,
    ): TileSource =
        if (TestTileSourceBinding.useProduction) {
            // The production join function, verbatim, so the disk-cache effect a
            // Settings test claims is the real `TileFetcher.clearCache`.
            BindingsModule.provideTileSource(production)
        } else {
            fake
        }

    @Provides
    @Singleton
    fun provideFakeScheduler(): FakeScheduler = FakeScheduler()

    @Provides
    @Singleton
    fun provideRefreshScheduler(
        production: WorkManagerRefreshScheduler,
        fake: FakeScheduler,
    ): RefreshScheduler =
        if (TestSchedulerBinding.useProduction) {
            // The production join *function*, verbatim. What this exercises is the
            // function, not the Dagger binding: `@TestInstallIn(replaces = …)` keeps
            // `BindingsModule` out of the component, so its install is still only
            // exercised in production. `RefreshSchedulerGraphTest` pins the join.
            BindingsModule.provideRefreshScheduler(production)
        } else {
            fake
        }
}

/**
 * Which [RefreshScheduler] the graph gets. `useProduction` swaps the fake for the
 * production [WorkManagerRefreshScheduler] so a test can resolve the real one from
 * the graph. Set it in an instance initialiser: Dagger resolves the binding when the
 * Hilt component is created, which is before `@Before`, and reset it in `@After` so
 * it cannot leak into another test class.
 */
object TestSchedulerBinding {
    var useProduction: Boolean = false
}

/**
 * Which [TileSource] the graph gets. `useProduction` swaps the fake for the
 * production [TileFetcher] so a test can drive the real disk-cache effect. Set it in
 * an instance initialiser (Dagger resolves the binding when the component is created,
 * which is before `@Before`) and reset it in `@After` so it cannot leak.
 */
object TestTileSourceBinding {
    var useProduction: Boolean = false
}
