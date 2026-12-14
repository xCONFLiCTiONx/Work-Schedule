package com.xconflictionx.workschelule

import com.xconflictionx.workschelule.data.CustomAlarmEntity
import com.xconflictionx.workschelule.utils.AlarmReceiver
import com.xconflictionx.workschelule.utils.AlarmScheduler
import com.xconflictionx.workschelule.utils.DailySyncScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AlarmSchedulerTest {

    @Test
    fun repeatingAlarmSkipsDismissedTodayOccurrence() {
        val refCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayDow = refCal.get(Calendar.DAY_OF_WEEK)
        val tomorrowDow = (todayDow % 7) + 1

        val alarm = CustomAlarmEntity(
            id = 42,
            label = "Morning",
            hour = 7,
            minute = 0,
            daysOfWeek = "$todayDow,$tomorrowDow",
            isEnabled = true
        )

        val firstTrigger = AlarmScheduler.calculateNextTriggerTime(alarm, refCal.timeInMillis)
        assertNotNull(firstTrigger)

        // When dismissed 45 minutes early, scheduling strictly after firstTrigger advances to tomorrow
        val nextTrigger = AlarmScheduler.calculateNextTriggerTime(alarm, firstTrigger!! + 60_000L)
        assertNotNull(nextTrigger)
        assertTrue(nextTrigger!! > firstTrigger + 12L * 60L * 60L * 1000L)
    }

    @Test
    fun preAlarmLeadIsExactlyOneHour() {
        assertEquals(3_600_000L, AlarmScheduler.PRE_ALARM_LEAD_MS)
    }

    @Test
    fun requestCodeOffsetsAreAllDistinct() {
        val offsets = listOf(
            0,
            AlarmScheduler.PRE_ALARM_SHIFT_OFFSET,
            AlarmScheduler.SNOOZE_SHIFT_OFFSET,
            AlarmScheduler.CUSTOM_ALARM_REQ_OFFSET,
            AlarmScheduler.PRE_ALARM_CUSTOM_OFFSET,
            AlarmScheduler.SNOOZE_CUSTOM_OFFSET,
            AlarmScheduler.REMINDER_REQ_OFFSET,
            AlarmReceiver.PRE_ALARM_DISMISS_REQ_OFFSET,
            DailySyncScheduler.DAILY_SYNC_REQ_CODE,
            AlarmScheduler.SHOW_APP_REQ_CODE
        )
        assertEquals(offsets.size, offsets.toSet().size)
    }
}
