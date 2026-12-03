package com.crowleysimon.weather.di

import android.content.Context
import com.crowleysimon.weather.network.HttpDefaults
import com.crowleysimon.weather.network.TileFetcher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TileCacheDir

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = HttpDefaults.client()

    @Provides
    @Singleton
    @TileCacheDir
    fun provideTileCacheDir(@ApplicationContext context: Context): File =
        File(context.cacheDir, "tiles")

    @Provides
    @Singleton
    fun provideTileFetcher(
        client: OkHttpClient,
        @TileCacheDir cacheDir: File,
    ): TileFetcher = TileFetcher(client, cacheDir, TileFetcher.DEFAULT_CAP_BYTES)
}
