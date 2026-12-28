package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.*
import com.meminzazo.alarmsbb.presentation.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SelectorTest {
    private val day = LocalDate.of(2026, 12, 28)
    private val alarm = Alarm(date = day.toString(), time = "06:02")

    @Test fun wheelChoosesNearestCenterAndWraps() {
        for (size in listOf(24, 60)) {
            assertEquals(size - 1, centerRow(size - 2, 35, 72) % size)
            assertEquals(0, centerRow(size - 2, 36, 72) % size)
            assertEquals(0, centerRow(size - 1, 0, 72) % size)
            assertEquals(1, centerRow(size, 0, 72) % size)
        }
    }

    @Test fun calendarStartsSundayButWeekdaysKeepIsoIds() {
        assertEquals(listOf(7,1,2,3,4,5,6), week.map { it.value })
        val days = monthGrid(YearMonth.from(day))
        assertEquals(42, days.size)
        assertEquals(LocalDate.of(2026,11,29), days.first())
        assertEquals(day, days[29])
        assertEquals(LocalDate.of(2027,1,9), days.last())
    }

    @Test fun leapDayAndSixWeekMonthsFit() {
        for (month in listOf(YearMonth.of(2028,2), YearMonth.of(2026,8))) {
            val grid = monthGrid(month)
            assertEquals(DayOfWeek.SUNDAY, grid.first().dayOfWeek)
            assertEquals(month.lengthOfMonth(), grid.count { YearMonth.from(it) == month })
            assertTrue(grid.zipWithNext().all { (a,b) -> a.plusDays(1) == b })
        }
    }

    @Test fun choosingOneDateReplacesRepeatOnlyOnTheNewDraft() {
        val weekly = alarm.copy(weekdays = "1234567")
        assertEquals(alarm.copy(date = "2026-12-30"), weekly.onDate(day.plusDays(2)))
        assertEquals("1234567", weekly.weekdays)
    }

    @Test fun explicitDatesStayPutAndNewAlarmsUseNextOccurrence() {
        val now = day.atTime(20,15)
        val early = alarm.atTime(LocalTime.of(6,2), false, now)
        assertEquals("2026-12-29", early.date)
        assertEquals("2026-12-28", early.atTime(LocalTime.of(23,59), false, now).date)
        assertEquals("2026-12-29", early.atTime(LocalTime.of(23,59), true, now).date)
        assertEquals("00:00", early.atTime(LocalTime.MIDNIGHT, false, now).time)
    }

    @Test fun workWheelKeepsEntryAndComputesOvernightLead() {
        val shift = Shift(day, LocalTime.of(1,30), LocalTime.of(9,30))
        val edited = shift.withWakeTime(LocalTime.of(23,0))!!
        assertEquals(shift.copy(lead = 150), edited)
        assertEquals(day.minusDays(1).atTime(23,0), edited.alarm)
        assertEquals(0, shift.withWakeTime(shift.start!!)!!.lead)
        assertEquals(1439, shift.withWakeTime(LocalTime.of(1,31))!!.lead)
        assertNull(shift.copy(start = null).withWakeTime(LocalTime.NOON))
    }

    @Test fun onlyMovedSavedShiftsCarryAnOldDate() {
        val draft = Draft(date = day, start = LocalTime.NOON, originalDate = day)
        assertNull(draft.shift()!!.movedFrom)
        val tomorrow = day.plusDays(1)
        assertEquals(day, draft.copy(date = tomorrow).shift()!!.movedFrom)
        assertNull(draft.copy(date = tomorrow, originalDate = null).shift()!!.movedFrom)
        assertEquals(day, draft.copy(date = tomorrow, rest = true).shift()!!.movedFrom)
    }
}
