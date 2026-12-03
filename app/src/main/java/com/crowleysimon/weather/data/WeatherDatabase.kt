package com.crowleysimon.weather.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocationEntity::class,
        CurrentEntity::class,
        HourlyEntity::class,
        DailyEntity::class,
    ],
    version = WeatherDatabase.VERSION,
    exportSchema = false,
)
abstract class WeatherDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun forecastDao(): ForecastDao

    companion object {
        const val VERSION = 2
        const val NAME = "weather.db"
    }
}
