package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class AlarmLifecycleTest {
    private val zone = ZoneId.of("America/Mexico_City")
    private val day = LocalDate.of(2026, 12, 27)
    private val morning = day.atTime(7, 0)
    private val now = morning.atZone(zone).toInstant()
    private val personal = Alarm(date = day.toString(), time = "07:00",
        useDefaults = false, profile = AlarmProfile(volume = 45))
    private val shift = Shift(day, LocalTime.of(9, 0))
    private val work = Alarm.fromShift(shift, null, now.minusSeconds(60), zone)!!

    @Test fun editAfterDismissOffersTomorrowWithoutChangingSavedAlarm() {
        val off = personal.afterRing(now, zone)
        val draft = off.forEditing(morning.plusMinutes(1))
        assertEquals(off.copy(date = "2026-12-28"), draft)
        assertEquals("2026-12-27", off.date)
        assertFalse(off.enabled)
        assertFalse(off.completedBy(personal))
        assertFalse(off.expiredWork(now, zone))
        val activated = draft.copy(enabled = true).next(now, zone)
        assertEquals(morning.plusDays(1).atZone(zone).toInstant().toEpochMilli(), activated.trigger)
    }

    @Test fun usesDateOfEditingIncludingYearRollover() {
        val off = personal.afterRing(now, zone)
        assertEquals("2027-01-01", off.forEditing(LocalDateTime.of(2026, 12, 31, 2, 0)).date)
    }

    @Test fun futureWeeklyWorkAndSnoozedAlarmsKeepTheirDate() {
        val later = personal.copy(time = "13:00")
        val weekly = personal.copy(weekdays = "17")
        val snoozed = personal.snooze(now)!!
        for (alarm in listOf(later, weekly, snoozed, work)) {
            assertEquals(alarm, alarm.forEditing(morning.plusMinutes(1)))
        }
        assertTrue(weekly.afterRing(now, zone).enabled)
    }

    @Test fun discardOnlyRemovesTheCompletedWorkOccurrence() {
        val saved = work.afterRing(now, zone)
        assertTrue(saved.completedBy(work))
        assertFalse(work.snooze(now)!!.completedBy(work))
        assertFalse(saved.copy(time = "08:00").completedBy(work))
        assertFalse(saved.copy(enabled = true).completedBy(work))
        assertFalse(saved.completedBy(personal))
    }

    @Test fun restorePreservesSnoozeAndDeliveryGraceButDropsExpiredWork() {
        assertFalse(work.expiredWork(now.plusSeconds(40), zone))
        assertTrue(work.expiredWork(now.plusSeconds(61), zone))
        assertTrue(work.afterRing(now, zone).expiredWork(now, zone))
        assertFalse(work.snooze(now)!!.expiredWork(now.plusSeconds(150), zone))
        assertFalse(work.copy(enabled = false, trigger = 0).expiredWork(now.minusSeconds(60), zone))
    }

    @Test fun nightShiftIsRemovedByShiftDateEvenWhenAlarmIsTheNightBefore() {
        val early = shift.copy(date = day.plusDays(1), start = LocalTime.of(1, 0))
        val alarm = Alarm.fromShift(early, null, now, zone)!!
        assertEquals("work:2026-12-28", alarm.id)
        assertEquals("2026-12-27", alarm.date)
        assertTrue(early.upcoming(day.atTime(22, 59)))
        assertFalse(early.upcoming(day.atTime(23, 1)))
    }

    @Test fun pastRostersDoNotCreateHistory() {
        assertFalse(shift.upcoming(morning))
        assertTrue(shift.upcoming(morning.minusMinutes(1)))
        assertTrue(shift.copy(start = null).upcoming(morning))
        assertFalse(shift.copy(start = null).upcoming(morning.plusDays(1)))
    }
}
