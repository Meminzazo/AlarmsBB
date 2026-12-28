package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.usecase.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RosterTest {
    // Boundaries transcribed from the week 51 screenshot. Tuesday and Wednesday share one cell.
    private val x = listOf(1,154,225,298,370,442,514,586,658,730,802)
    private val y = listOf(2,31,59,97,136,175,213,252,290,329)
    private val dates = (14..20).map { "$it-dic-26" }

    private fun grid(scale: Int = 1, merged: Boolean = true): RosterGrid {
        return requireNotNull(RosterGrid.locate(805 * scale, 331 * scale) { px, py ->
            val col = px / scale
            val row = py / scale
            when {
                row in y && col in 1..802 -> true
                row < 59 || row > 329 -> false
                merged && col == 370 && row in 214..251 -> false
                col in x -> true
                row == 79 && col in 225..730 -> true
                row == 233 && col in 154..730 && col !in 298..442 -> true
                else -> false
            }
        })
    }

    private fun read(
        names: Map<Int, String> = mapOf(3 to "Alex Perez"),
        headers: List<String> = dates,
        rest: String = "DESCANSO",
        lead: Int = 120,
        scale: Int = 1,
        merged: Boolean = true,
        start: String = "15:30",
        end: String = "00:00",
        target: String = "Alex Perez"
    ) = runBlocking {
        ReadRoster.read(grid(scale, merged), lead, target) { areas ->
            areas.map {
                val left = it.left / scale
                val top = it.top / scale
                val person = y.indexOf(top) - 3
                when {
                    left == 1 -> names[person] ?: "Otro colaborador"
                    left >= 730 -> error("Se incluyó el total de horas")
                    top in 77..79 -> headers[x.indexOf(left) - 2]
                    top in 213..232 && left in 298..441 -> if (it.height / scale > 30) rest else ""
                    top == 213 -> start
                    top == 232 -> end
                    else -> "09:00"
                }
            }
        }
    }

    @Test fun requiresLocalNameBeforeReadingSharedTable() {
        assertThrows(RosterIssue::class.java) { read(target = "") }
        val rows = read(names = mapOf(3 to "Persona Prueba"), target = "Persona Prueba")
        assertEquals(LocalTime.of(15,30), rows.first().start)
    }

    @Test fun week51UsesOnlySelectedRowAndSkipsMergedRest() {
        val rows = read()
        assertEquals(7, rows.size)
        assertEquals((14..20).map { LocalDate.of(2026,12,it) }, rows.map { it.date })
        assertEquals(listOf(15,16), rows.filter { it.rest }.map { it.date!!.dayOfMonth })
        val shifts = rows.map { it.shift()!! }
        assertEquals(listOf(14,17,18,19,20).map { LocalDate.of(2026,12,it).atTime(13,30) },
            shifts.mapNotNull { it.alarm })
        assertTrue(shifts.filter { it.start != null }.all { it.end == LocalTime.MIDNIGHT })
    }

    @Test fun normalizesNamesAndHonorsCustomLeadAndScale() {
        val rows = read(mapOf(3 to "ALEX  PÉREZ"), scale = 2, lead = 45)
        assertEquals(LocalTime.of(14,45), rows.first().shift()!!.alarm!!.toLocalTime())
    }

    @Test fun findsPersonAfterReordering() {
        val rows = read(mapOf(1 to "Alex Perez"))
        assertTrue(rows.all { it.start == LocalTime.of(9,0) })
    }

    @Test fun missingOrDuplicateNamesStopImport() {
        assertThrows(RosterIssue::class.java) { read(mapOf(2 to "Alex Perez Diaz")) }
        assertThrows(RosterIssue::class.java) { read(mapOf(1 to "Alex Perez", 3 to "Alex Pérez")) }
    }

    @Test fun yearBoundaryAndMissingHeader() {
        val rows = read(headers = listOf("28-dic-26","29-dic-26","30-dic-26","31-dic-26","","02-ene-27","03-ene-27"))
        assertEquals(LocalDate.of(2027,1,1), rows[4].date)
        assertTrue(rows[4].source.contains("Verifica"))
    }

    @Test fun conflictingDatesOrNoDatesStopImport() {
        assertThrows(RosterIssue::class.java) { read(headers = dates.dropLast(1) + "21-dic-26") }
        assertThrows(RosterIssue::class.java) { read(headers = List(7) { "" }) }
    }

    @Test fun unreadableEntryDoesNotBecomeMidnightOrRest() {
        val rows = read(start = "??:30", end = "")
        assertTrue(rows.filterIndexed { i, _ -> i !in 1..2 }.all { !it.rest && it.shift() == null })
    }

    @Test fun blankCellsAndArbitraryBannersAreDaysOff() {
        for (label in listOf("", "Vacaciones", "Permiso especial", "Día no laborable", "Cierre anual 2026")) {
            for (merged in listOf(true, false)) {
                val rows = read(rest = label, merged = merged)
                assertEquals(listOf(1, 2), rows.indices.filter { rows[it].rest })
                assertTrue(rows.filter { it.rest }.all { it.shift()!!.alarm == null })
            }
        }
        assertTrue(read(start = "", end = "", rest = "").all { it.rest && it.shift()!!.alarm == null })
    }

    @Test fun partialShiftsKeepTheKnownTimeForReview() {
        val onlyExit = read(start = "", end = "18:30").first()
        assertFalse(onlyExit.rest)
        assertEquals(LocalTime.of(18, 30), onlyExit.end)
        assertNull(onlyExit.shift())
        assertTrue(onlyExit.source.contains("Revisa la entrada"))
        val onlyEntry = read(end = "").first()
        assertFalse(onlyEntry.rest)
        assertEquals(LocalTime.of(15, 30), onlyEntry.start)
        assertTrue(onlyEntry.source.contains("Revisa la salida"))
    }

    @Test fun timesVisibleOnlyInFullCellAreNotSilentlyDiscarded() {
        val rows = read(rest = "08:00 16:00")
        assertTrue(rows.slice(1..2).all { !it.rest && it.shift() == null })
    }

    @Test fun independentDaysCanAlsoBeOff() {
        assertEquals(2, read(merged = false, rest = "vacaciones").count { it.rest })
    }

    @Test fun noShiftIntoTotalsWhenNameDividerIsMissing() {
        assertNull(RosterGrid.locate(805, 331) { col, row ->
            row in y && col in 1..802 || row in 59..329 && col in x && col != 154
        })
    }

    @Test fun conflictingYearAfterRetryStillBlocksImport() {
        val table = grid()
        val headers = listOf("28-dic-26", "29-dic-26", "30-dic-26", "31-dic-26",
            "01-ene-21", "02-ene-27", "03-ene-27")
        assertThrows(RosterIssue::class.java) {
            runBlocking {
                ReadRoster.read(table, 120, "Alex Perez", retry = { areas ->
                    assertEquals(listOf(table.dates[4]), areas)
                    listOf("01-ene-21")
                }) { areas ->
                    areas.map { area ->
                        when (area) {
                            table.names[3] -> "Alex Perez"
                            in table.dates -> headers[table.dates.indexOf(area)]
                            else -> "09:00"
                        }
                    }
                }
            }
        }
    }

    @Test fun sharedScheduleNeverUsesTheIndividualParserWhenBordersAreMissing() {
        assertTrue(ReadRoster.looksShared(listOf("COLABORADOR", "Entrada 15:30")))
        assertTrue(ReadRoster.looksShared(listOf(dates.joinToString(" "))))
        assertFalse(ReadRoster.looksShared(listOf("25/12/2026 07:00 - 15:00", "26/12/2026 Descanso")))
        assertNull(RosterGrid.locate(800, 330) { _, _ -> false })
    }
}
