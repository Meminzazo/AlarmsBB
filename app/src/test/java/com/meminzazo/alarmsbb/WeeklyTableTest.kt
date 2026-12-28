package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.usecase.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

// Grid geometry from the four spreadsheets with fictional shifts and names.
class WeeklyTableTest {
    private fun checkWeek(
        monday: String, x: List<Int>, y: List<Int>, shifts: List<String?>,
        merged: IntRange = IntRange.EMPTY, holiday: String = "DESCANSO", compressed: Boolean = false
    ) = runBlocking {
        val start = LocalDate.parse(monday)
        val grid = requireNotNull(RosterGrid.locate(x.last() + 2, y.last() + 2) { col, row ->
            when {
                row in y -> col in x.first()..x.last() && (!compressed || col % 5 != 3)
                row !in y[2]..y.last() -> false
                row == (y[2] + y[3]) / 2 && col in x[2]..x[9] -> true
                compressed && (col == x.first() || col == x.last()) -> false
                col !in x -> false
                row in y[6] until y[7] && x.indexOf(col) - 3 in merged && x.indexOf(col) - 2 in merged -> false
                monday == "2026-12-28" && row in y[3] until y[6] && col in x[3]..x[8] -> false
                else -> true
            }
        })
        assertEquals(6, grid.names.size)
        val retried = mutableListOf<Area>()
        fun recognize(area: Area, retry: Boolean): String {
            if (area.right == x[1]) {
                if (area.top != y[6]) return "Otra persona"
                return if (compressed && !retry) "Nomb..." else "N0mbre de Prueba"
            }
            val day = x.indexOf(area.left) - 2
            require(day in 0..6)
            if (area.bottom == y[3]) {
                val date = start.plusDays(day.toLong())
                if (compressed && !retry && day == 4) return "01-ene-21"
                return "${date.dayOfMonth}-" + if (date.year == 2026) "dic-26" else "ene-27"
            }
            require(area.top >= y[6] && area.bottom <= y[7])
            val shift = shifts[day]
            if (shift == null) {
                return if (area.height == y[7] - y[6]) holiday else ""
            }
            val entry = area.top == y[6]
            if (compressed && entry && day == 1 && !retry) return "??:00"
            val time = if (entry) shift.substringBefore('-') else shift.substringAfter('-')
            return if (!compressed) time else when (day) {
                0 -> time.replace(":", "")
                2 -> time.replace('0', 'O')
                3 -> time.replace('1', 'I').replace(':', ';')
                else -> time
            }
        }
        val rows = ReadRoster.read(grid, 120, "Nombre de Prueba", retry = { cells ->
            retried.addAll(cells)
            cells.map { recognize(it, true) }
        }) { cells -> cells.map { recognize(it, false) } }
        assertEquals(7, rows.size)
        if (compressed) {
            assertTrue(grid.names.all { it in retried })
            assertTrue(grid.dates[4] in retried)
            assertFalse(grid.dates.first() in retried)
        }
        rows.forEachIndexed { i, row ->
            val day = start.plusDays(i.toLong())
            val expected = shifts[i]
            val entry = expected?.substringBefore('-')?.let(LocalTime::parse)
            val exit = expected?.substringAfter('-')?.let(LocalTime::parse)
            assertEquals(day, row.date)
            assertEquals(expected == null, row.rest)
            assertEquals(entry, row.start)
            assertEquals(exit, row.end)
            assertEquals(entry?.let { day.atTime(it).minusHours(2) }, row.shift()!!.alarm)
        }
    }

    @Test fun week50SeparateRestDaysAndDifferentStarts() = checkWeek("2026-12-07",
        listOf(3,242,350,458,566,674,782,890,998,1106,1213),
        listOf(6,49,92,147,205,263,320,378,436,494),
        listOf(null,"07:30-16:00","10:00-18:30","10:00-18:30","10:00-18:30",null,"16:30-00:00"))

    @Test fun week51MergedRestAndMidnight() = checkWeek("2026-12-14",
        listOf(1,154,225,298,370,442,514,586,658,730,802),
        listOf(2,31,59,97,136,175,213,252,290,329),
        List(7) { if (it in 1..2) null else "16:30-00:00" }, merged = 1..2)

    @Test fun week52ChristmasMeansSevenDaysOff() = checkWeek("2026-12-21",
        listOf(3,154,226,298,370,442,514,586,658,730,802),
        listOf(3,31,60,98,136,175,213,252,291,329),
        List(7) { null }, merged = 0..6, holiday = "FELIZ NAVIDAD")

    @Test fun week53HolidayForOtherEmployeesOnly() = checkWeek("2026-12-28",
        listOf(1,153,225,297,369,441,513,584,656,728,799),
        listOf(3,31,60,98,136,175,213,252,291,329),
        listOf("13:00-21:00","13:00-21:00","08:00-16:30","11:30-19:30",
            "13:00-21:00","08:00-16:30","07:00-15:30"), compressed = true)

    @Test fun newYearBannerOnSelectedRowMeansNoShifts() = checkWeek("2026-12-28",
        listOf(1,153,225,297,369,441,513,584,656,728,799),
        listOf(3,31,60,98,136,175,213,252,291,329),
        List(7) { null }, merged = 0..6, holiday = "¡Feliz Año Nuevo!")
}
