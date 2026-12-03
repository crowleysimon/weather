package com.crowleysimon.weather.di

import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.OpenMeteoClient
import com.crowleysimon.weather.network.PlaceSearch
import com.crowleysimon.weather.network.RadarSource
import com.crowleysimon.weather.network.RainViewerClient
import com.crowleysimon.weather.network.TileFetcher
import com.crowleysimon.weather.network.TileSource
import com.crowleysimon.weather.work.ForecastRefresher
import com.crowleysimon.weather.work.OpenMeteoRefresher
import com.crowleysimon.weather.work.RefreshScheduler
import com.crowleysimon.weather.work.WorkManagerRefreshScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Interface bindings; tests replace this module wholesale (see TestBindingsModule). */
@Module
@InstallIn(SingletonComponent::class)
object BindingsModule {
    @Provides
    @Singleton
    fun provideForecastSource(client: OpenMeteoClient): ForecastSource = client

    @Provides
    @Singleton
    fun providePlaceSearch(client: OpenMeteoClient): PlaceSearch = client

    @Provides
    @Singleton
    fun provideForecastRefresher(refresher: OpenMeteoRefresher): ForecastRefresher = refresher

    @Provides
    @Singleton
    fun provideRadarSource(client: RainViewerClient): RadarSource = client

    @Provides
    @Singleton
    fun provideTileSource(fetcher: TileFetcher): TileSource = fetcher

    @Provides
    @Singleton
    fun provideRefreshScheduler(scheduler: WorkManagerRefreshScheduler): RefreshScheduler = scheduler
}
