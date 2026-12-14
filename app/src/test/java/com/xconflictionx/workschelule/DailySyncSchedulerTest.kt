package com.xconflictionx.workschelule

import com.xconflictionx.workschelule.utils.DailySyncScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DailySyncSchedulerTest {
    private val zone: ZoneId = ZoneId.of("America/Chicago")

    @Test
    fun nextSyncBeforeTargetTimeIsToday() {
        val now = LocalDateTime.of(2026, 12, 13, 6, 30, 0)
        val nextMillis = DailySyncScheduler.calculateNextSyncTimeMillis(
            syncHour = 8,
            syncMinute = 0,
            now = now,
            zoneId = zone
        )
        val expectedMillis = LocalDateTime.of(2026, 12, 13, 8, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedMillis, nextMillis)
    }

    @Test
    fun nextSyncAfterTargetTimeIsTomorrow() {
        val now = LocalDateTime.of(2026, 12, 13, 8, 5, 0)
        val nextMillis = DailySyncScheduler.calculateNextSyncTimeMillis(
            syncHour = 8,
            syncMinute = 0,
            now = now,
            zoneId = zone
        )
        val expectedMillis = LocalDateTime.of(2026, 12, 14, 8, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedMillis, nextMillis)
    }

    @Test
    fun nextSyncWithMinLeadSkipsImmediateJitter() {
        val now = LocalDateTime.of(2026, 12, 13, 7, 59, 59)
        val nextMillis = DailySyncScheduler.calculateNextSyncTimeMillis(
            syncHour = 8,
            syncMinute = 0,
            now = now,
            minLeadSeconds = 120L,
            zoneId = zone
        )
        val expectedMillis = LocalDateTime.of(2026, 12, 14, 8, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedMillis, nextMillis)
    }

    @Test
    fun nextSyncRespectsCustomEveningTime() {
        val now = LocalDateTime.of(2026, 12, 13, 21, 0, 0)
        val nextMillis = DailySyncScheduler.calculateNextSyncTimeMillis(
            syncHour = 22,
            syncMinute = 30,
            now = now,
            zoneId = zone
        )
        val expectedMillis = LocalDateTime.of(2026, 12, 13, 22, 30, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedMillis, nextMillis)
    }

    @Test
    fun overdueWhenNeverSynced() {
        val now = LocalDateTime.of(2026, 12, 13, 7, 0, 0)
        assertTrue(
            DailySyncScheduler.isDailySyncOverdue(
                syncHour = 8,
                syncMinute = 0,
                lastSyncMillis = 0L,
                now = now,
                zoneId = zone
            )
        )
    }

    @Test
    fun notOverdueBeforeTodaySyncIfSyncedYesterday() {
        val yesterdaySync = LocalDateTime.of(2026, 12, 12, 8, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 13, 7, 55, 0)
        assertFalse(
            DailySyncScheduler.isDailySyncOverdue(
                syncHour = 8,
                syncMinute = 0,
                lastSyncMillis = yesterdaySync,
                now = now,
                zoneId = zone
            )
        )
    }

    @Test
    fun overdueAfterTodaySyncIfLastSyncWasYesterday() {
        val yesterdaySync = LocalDateTime.of(2026, 12, 12, 8, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 13, 8, 5, 0)
        assertTrue(
            DailySyncScheduler.isDailySyncOverdue(
                syncHour = 8,
                syncMinute = 0,
                lastSyncMillis = yesterdaySync,
                now = now,
                zoneId = zone
            )
        )
    }

    @Test
    fun notOverdueWithinEarlyWakeupTolerance() {
        val slightlyEarlySync = LocalDateTime.of(2026, 12, 13, 7, 59, 59, 500_000_000)
            .atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 13, 8, 0, 1)
        assertFalse(
            DailySyncScheduler.isDailySyncOverdue(
                syncHour = 8,
                syncMinute = 0,
                lastSyncMillis = slightlyEarlySync,
                now = now,
                zoneId = zone
            )
        )
    }

    @Test
    fun notOverdueLaterSameDayAfterSyncSucceeded() {
        val morningSync = LocalDateTime.of(2026, 12, 13, 8, 0, 2)
            .atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 13, 14, 0, 0)
        assertFalse(
            DailySyncScheduler.isDailySyncOverdue(
                syncHour = 8,
                syncMinute = 0,
                lastSyncMillis = morningSync,
                now = now,
                zoneId = zone
            )
        )
    }
}
