package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.*
import com.meminzazo.alarmsbb.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ScheduleTest {
    private val today = LocalDate.of(2026, 12, 25)
    private fun parse(vararg lines: String) = ReadSchedule.parse(lines.toList(), today, 120)
    private val morning = Shift(today, LocalTime.of(7, 0))

    @Test fun cellsUseVisualOrder() {
        val cells = listOf(Cell("07:00", 110, 9, 16), Cell("26/12", 2, 32, 16), Cell("25/12", 2, 10, 16))
        assertEquals(listOf("25/12 07:00", "26/12"), ReadSchedule.rows(cells))
    }

    @Test fun calculatesFirstEntrance() {
        val row = parse("25/12/2026 15:00 19:00", "25/12/2026 07:00 11:00").single()
        assertEquals(today.atTime(5,0), row.shift()?.alarm)
        assertEquals(LocalTime.of(11,0), row.end)
    }

    @Test fun restIsSilent() {
        val row = parse("Viernes 25 DESCANSO").single().shift()!!
        assertNull(row.alarm)
        assertNull(Alarm.fromShift(row, null, Instant.EPOCH))
    }

    @Test fun midnightAndNewYear() {
        val row = parse("01/01 1:15 a. m. - 9:00 am").single().shift()!!
        assertEquals(LocalDateTime.of(2026,12,31,23,15), row.alarm)
        assertEquals("2026-12-31", Alarm.fromShift(row, null, Instant.EPOCH)?.date)
    }

    @Test fun twelveHourFormat() {
        val row = parse("25 de diciembre de 2026 12:00 pm - 8:00 pm").single()
        assertEquals(LocalTime.NOON, row.start)
        assertEquals(LocalTime.of(20,0), row.end)
        assertEquals(LocalTime.MIDNIGHT, parse("25/12 12:00 AM").single().start)
    }

    @Test fun uncertainRowsRequireCorrection() {
        parse("31/02 07:00", "25/12 26:90", "26/12 libre 08:00", "10:30").forEach { assertNull(it.shift()) }
    }

    @Test fun exactAlarmCanBePreparedDaysBeforeShift() {
        val alarm = Alarm.fromShift(morning, null, Instant.parse("2026-12-18T05:00:00Z"), ZoneOffset.UTC)!!
        assertEquals(Instant.parse("2026-12-25T05:00:00Z").toEpochMilli(), alarm.trigger)
    }

    @Test fun reimportPreservesOnlyUnchangedDispatch() {
        val sent = morning.copy(sent = true)
        assertTrue(morning.merge(sent).sent)
        assertFalse(morning.copy(lead = 30).merge(sent).sent)
        assertFalse(Shift(today, null).merge(sent).sent)
    }

    @Test fun duplicateDateChoosesEarliestRange() {
        val rows = parse("25/12 16:00-20:00 08:00-12:00")
        assertEquals(today.atTime(6,0), rows.single().shift()?.alarm)
    }
}
