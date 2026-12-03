package com.crowleysimon.weather.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ForecastDao {
    @Query("SELECT * FROM current_conditions WHERE locationId = :locationId")
    fun observeCurrent(locationId: String): Flow<CurrentEntity?>

    @Query(
        "SELECT * FROM hourly WHERE locationId = :locationId AND `startEpochMs` >= :fromMs " +
            "ORDER BY `startEpochMs` ASC",
    )
    fun observeHourly(locationId: String, fromMs: Long): Flow<List<HourlyEntity>>

    @Query("SELECT * FROM daily WHERE locationId = :locationId ORDER BY `dateEpochMs` ASC LIMIT 7")
    fun observeDaily(locationId: String): Flow<List<DailyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCurrent(current: CurrentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHourly(rows: List<HourlyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDaily(rows: List<DailyEntity>)

    @Query("DELETE FROM hourly WHERE locationId = :locationId AND `startEpochMs` < :beforeMs")
    suspend fun pruneHourly(locationId: String, beforeMs: Long)

    @Query("DELETE FROM daily WHERE locationId = :locationId AND `dateEpochMs` < :beforeMs")
    suspend fun pruneDaily(locationId: String, beforeMs: Long)

    @Query("DELETE FROM current_conditions WHERE locationId = :locationId")
    suspend fun deleteCurrentFor(locationId: String)

    @Query("DELETE FROM hourly WHERE locationId = :locationId")
    suspend fun deleteHourlyFor(locationId: String)

    @Query("DELETE FROM daily WHERE locationId = :locationId")
    suspend fun deleteDailyFor(locationId: String)

    @Transaction
    suspend fun deleteForecastFor(locationId: String) {
        deleteCurrentFor(locationId)
        deleteHourlyFor(locationId)
        deleteDailyFor(locationId)
    }
}
