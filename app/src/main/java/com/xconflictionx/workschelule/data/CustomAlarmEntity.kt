package com.xconflictionx.workschelule.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_alarms")
data class CustomAlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val label: String,
    val hour: Int,
    val minute: Int,
    val daysOfWeek: String = "", // Comma-separated Calendar.DAY_OF_WEEK ints (1=Sun..7=Sat)
    val dateMillis: Long? = null,
    val isEnabled: Boolean = true,
    val isSnoozeEnabled: Boolean = true
)
