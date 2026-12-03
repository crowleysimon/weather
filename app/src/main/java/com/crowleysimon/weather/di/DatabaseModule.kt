package com.crowleysimon.weather.di

import android.content.Context
import androidx.room.Room
import com.crowleysimon.weather.data.DatabaseMigrations
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.LocationDao
import com.crowleysimon.weather.data.WeatherDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): WeatherDatabase =
        Room.databaseBuilder(context, WeatherDatabase::class.java, WeatherDatabase.NAME)
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

    @Provides
    fun provideLocationDao(database: WeatherDatabase): LocationDao = database.locationDao()

    @Provides
    fun provideForecastDao(database: WeatherDatabase): ForecastDao = database.forecastDao()
}
