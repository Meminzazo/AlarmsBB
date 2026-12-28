package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class AlarmTest {
    private val zone = ZoneId.of("America/Mexico_City")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026,12,day,hour,minute).atZone(zone).toInstant()
    private val friday = at(25, 10)
    private val single = Alarm(date = "2026-12-25", time = "13:30")
    private val shift = Shift(LocalDate.of(2026,12,25), LocalTime.of(15,30))

    @Test fun leadTimesAreDurationsBeforeWorkStarts() {
        val expected = mapOf(60 to "14:30", 120 to "13:30", 150 to "13:00", 165 to "12:45")
        expected.forEach { (lead, time) ->
            val draft = Draft(date = shift.date, start = shift.start, lead = lead)
            val alarm = Alarm.fromShift(draft.shift()!!, null, friday, zone)!!
            assertEquals(time, alarm.time)
        }
    }

    @Test fun twoAndAHalfHoursCanMoveAlarmToPreviousDay() {
        val early = shift.copy(start = LocalTime.of(1, 0), lead = 150)
        val alarm = Alarm.fromShift(early, null, at(24, 10), zone)!!
        assertEquals(at(24, 22, 30).toEpochMilli(), alarm.trigger)
    }

    @Test fun onceThenOff() {
        val alarm = single.next(friday, zone)
        assertEquals(at(25,13,30).toEpochMilli(), alarm.trigger)
        assertFalse(alarm.afterRing(at(25,13,30), zone).enabled)
        assertFalse(single.next(at(26,1), zone).enabled)
    }

    @Test fun repeatingSchedulesNextSelectedDayAndSkipsWeekend() {
        val alarm = single.copy(weekdays = "12345").next(friday, zone)
        assertEquals(at(28,13,30).toEpochMilli(), alarm.afterRing(at(25,13,30), zone).trigger)
    }

    @Test fun weeklyWrapsSevenDays() {
        val alarm = single.copy(weekdays = "4").next(at(24,14), zone)
        assertEquals(at(31,13,30).toEpochMilli(), alarm.trigger)
    }

    private val defaults = AlarmProfile(tone = "content://audio/1", background = "content://photo/1",
        volume = 30, gradual = false, vibration = 2, interval = 10, limit = 1)

    @Test fun personalAndShiftAlarmsFollowChangesWithoutMoving() {
        val personal = single.copy(weekdays = "135").next(friday, zone)
        val work = Alarm.fromShift(shift, null, friday, zone)!!
        for (alarm in listOf(personal, work, personal.copy(enabled = false, trigger = 0))) {
            assertTrue(alarm.useDefaults)
            val active = alarm.resolved(defaults)
            assertEquals(alarm.copy(profile = defaults), active)
            assertEquals(alarm, active.resolved(AlarmProfile()))
        }
    }

    @Test fun generalSnoozeSettingsControlIntervalAndLimit() {
        val delayed = single.resolved(defaults).snooze(friday)!!
        assertEquals(at(25, 10, 10).toEpochMilli(), delayed.trigger)
        assertNull(delayed.snooze(at(25, 10, 10)))
    }

    @Test fun personalOverrideIsIndependentUntilLinkedAgain() {
        val custom = single.resolved(defaults).copy(useDefaults = false)
        val changed = AlarmProfile(volume = 100, vibration = 0, limit = 0)
        assertEquals(defaults, custom.resolved(changed).profile)
        assertEquals(changed, custom.copy(useDefaults = true).resolved(changed).profile)
    }

    @Test fun profileEditKeepsLatestSnoozeOrDisabledState() {
        val edit = single.copy(useDefaults = false, profile = defaults)
        val delayed = single.snooze(friday)!!
        val disabled = single.copy(enabled = false)
        for (current in listOf(delayed, disabled)) {
            val saved = current.withPreferencesFrom(edit)
            assertEquals(current.copy(useDefaults = false, profile = defaults), saved)
            assertEquals(current, saved.withPreferencesFrom(single))
        }
    }

    @Test fun preferencesOnlyApplyToTheSameSchedule() {
        assertFalse(single.sameSchedule(null))
        assertFalse(single.sameSchedule(single.copy(time = "07:30")))
        assertFalse(single.sameSchedule(single.copy(weekdays = "135")))
        assertFalse(single.sameSchedule(single.copy(date = "2026-12-26")))
        assertFalse(single.sameSchedule(single.copy(id = "another")))
    }

    @Test fun customIntervalAndLimit() {
        val first = single.copy(useDefaults = false, profile = AlarmProfile(interval = 15, limit = 2)).snooze(friday)!!
        val second = first.snooze(at(25,10,15))!!
        assertEquals(at(25,10,30).toEpochMilli(), second.trigger)
        assertNull(second.snooze(at(25,10,30)))
        assertNull(single.resolved(AlarmProfile(limit = 0)).snooze(friday))
    }

    @Test fun snoozedRecurringAlarmResumesNormalSchedule() {
        val delayed = single.copy(weekdays = "56").snooze(at(25,13,30))!!
        val next = delayed.afterRing(at(25,13,35), zone)
        assertEquals(0, next.snoozes)
        assertEquals(at(26,13,30).toEpochMilli(), next.trigger)
    }

    @Test fun workAndPersonalDoNotShareKeys() {
        val alarm = Alarm.fromShift(shift,null,friday,zone)!!
        assertTrue(alarm.isWork())
        assertFalse(single.isWork())
        assertNotEquals(alarm.id, single.id)
        assertEquals(single.next(friday,zone).trigger, alarm.trigger)
    }

    @Test fun dayOffRemovesWorkAlarm() {
        val old = Alarm.fromShift(shift,null,friday,zone)
        assertNull(Alarm.fromShift(shift.copy(start = null),old,friday,zone))
    }

    @Test fun changedShiftUpdatesTimeButKeepsTone() {
        val old = Alarm.fromShift(shift,null,friday,zone)!!
            .copy(useDefaults = false, profile = AlarmProfile(tone = "custom"))
        val revised = Alarm.fromShift(shift.copy(lead = 30),old,friday,zone)!!
        assertEquals(old.id, revised.id)
        assertFalse(revised.useDefaults)
        assertEquals("custom", revised.resolved(AlarmProfile()).profile.tone)
        assertEquals(at(25,15).toEpochMilli(), revised.trigger)
    }

    @Test fun reimportDoesNotEnableDisabledShift() {
        val old = Alarm.fromShift(shift,null,friday,zone)!!.copy(enabled = false).next(friday,zone)
        assertEquals(old, Alarm.fromShift(shift,old,friday,zone))
        assertEquals(0L, old.trigger)
    }

    @Test fun shiftAfterMidnightUsesPreviousDay() {
        val early = shift.copy(start = LocalTime.of(1,30))
        val alarm = Alarm.fromShift(early,null,at(24,10),zone)!!
        assertEquals(at(24,23,30).toEpochMilli(), alarm.trigger)
        assertEquals(Alarm.key(shift.date), alarm.id)
    }

    @Test fun changeZoneKeepsLocalClockTime() {
        val alarm = single.next(friday,zone).next(at(24,10), ZoneOffset.UTC)
        assertEquals(Instant.parse("2026-12-25T13:30:00Z").toEpochMilli(), alarm.trigger)
    }
}
