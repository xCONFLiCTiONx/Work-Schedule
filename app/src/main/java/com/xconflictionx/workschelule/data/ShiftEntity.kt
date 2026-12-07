package com.xconflictionx.workschelule.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDateTime

data class Shift(
    val uid: String,
    val summary: String,
    val startTime: LocalDateTime,
    val endTime: LocalDateTime
)

@Entity(tableName = "shifts")
data class ShiftEntity(
    @PrimaryKey
    val uid: String,
    val summary: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val alarmScheduledTimeMillis: Long? = null,
    val isManualOverride: Boolean = false,
    val lastSyncedMillis: Long = System.currentTimeMillis()
)
