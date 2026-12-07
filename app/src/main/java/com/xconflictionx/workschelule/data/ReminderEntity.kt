package com.xconflictionx.workschelule.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ReminderType {
    ONE_TIME,
    DAILY,
    WEEKLY,
    DAY_OFF
}

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val label: String,
    val hour: Int,
    val minute: Int,
    val type: ReminderType = ReminderType.ONE_TIME,
    val daysOfWeek: String = "",
    val dateMillis: Long? = null,
    val isEnabled: Boolean = true
)
