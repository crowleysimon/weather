package com.crowleysimon.weather.di

import android.content.Context
import androidx.room.Room
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.LocationDao
import com.crowleysimon.weather.data.WeatherDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): WeatherDatabase =
        if (TestDatabaseBinding.useProductionFile) {
            // The production join function, verbatim: the real named file with the
            // real migrations, so an upgrade test starts from a legacy file on disk.
            DatabaseModule.provideDatabase(context)
        } else {
            Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        }

    @Provides
    fun provideLocationDao(database: WeatherDatabase): LocationDao = database.locationDao()

    @Provides
    fun provideForecastDao(database: WeatherDatabase): ForecastDao = database.forecastDao()
}

/**
 * Which database the graph opens. `useProductionFile` swaps the usual in-memory Room
 * for the production file-backed database, so a test can prepare a legacy v1 file at
 * the production path before the app opens it. Set it in a rule that runs before the
 * compose rule and reset it in `@After`; default false is today's behaviour.
 */
object TestDatabaseBinding {
    var useProductionFile: Boolean = false
}
