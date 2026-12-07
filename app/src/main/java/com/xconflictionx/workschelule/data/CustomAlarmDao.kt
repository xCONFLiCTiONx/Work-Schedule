package com.xconflictionx.workschelule.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomAlarmDao {
    @Query("SELECT * FROM custom_alarms ORDER BY hour ASC, minute ASC")
    fun getAllCustomAlarms(): Flow<List<CustomAlarmEntity>>

    @Query("SELECT * FROM custom_alarms ORDER BY hour ASC, minute ASC")
    suspend fun getAllCustomAlarmsOnce(): List<CustomAlarmEntity>

    @Query("SELECT * FROM custom_alarms WHERE id = :id LIMIT 1")
    suspend fun getCustomAlarmById(id: Int): CustomAlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomAlarm(alarm: CustomAlarmEntity): Long

    @Update
    suspend fun updateCustomAlarm(alarm: CustomAlarmEntity)

    @Delete
    suspend fun deleteCustomAlarm(alarm: CustomAlarmEntity)
}
