package com.xconflictionx.workschelule.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ShiftDao {
    @Query("SELECT * FROM shifts ORDER BY startTimeMillis ASC")
    fun getAllShifts(): Flow<List<ShiftEntity>>

    @Query("SELECT * FROM shifts ORDER BY startTimeMillis ASC")
    suspend fun getAllShiftsOnce(): List<ShiftEntity>

    @Query("SELECT * FROM shifts WHERE uid = :uid LIMIT 1")
    suspend fun getShiftByUid(uid: String): ShiftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShift(shift: ShiftEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShifts(shifts: List<ShiftEntity>)

    @Update
    suspend fun updateShift(shift: ShiftEntity)

    @Query("UPDATE shifts SET alarmScheduledTimeMillis = NULL WHERE uid = :uid")
    suspend fun clearShiftAlarm(uid: String)

    @Query("UPDATE shifts SET alarmScheduledTimeMillis = NULL, isManualOverride = 1 WHERE uid = :uid")
    suspend fun dismissShiftAlarm(uid: String)

    @Query("DELETE FROM shifts WHERE uid NOT IN (:activeUids)")
    suspend fun deleteStaleShifts(activeUids: List<String>)

    @Query("DELETE FROM shifts WHERE endTimeMillis < :cutoffMillis")
    suspend fun deletePastShifts(cutoffMillis: Long)
}
