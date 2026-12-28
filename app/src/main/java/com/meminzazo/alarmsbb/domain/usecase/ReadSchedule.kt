package com.meminzazo.alarmsbb.domain.usecase

import com.meminzazo.alarmsbb.domain.model.Draft
import java.time.*
import java.time.temporal.ChronoUnit.DAYS
import java.text.Normalizer
import kotlin.math.abs

data class Cell(val text: String, val x: Int, val y: Int, val height: Int)

object ReadSchedule {
    private val numeric = Regex("""\b(\d{1,2})[/-](\d{1,2})(?:[/-](\d{4}|\d{2}))?\b""")
    private val months = "ene feb mar abr may jun jul ago sep oct nov dic".split(" ")
    private val named = Regex("""\b(\d{1,2})\s+(?:de\s+)?(ene|feb|mar|abr|may|jun|jul|ago|sep|oct|nov|dic)[a-z]*(?:\s+(?:de\s+)?(\d{4}))?\b""")
    private val weekday = Regex("""\b(lun|mar|mie|jue|vie|sab|dom)[a-z]*\.?\s+(\d{1,2})\b""")
    private val clock = Regex("""(?<!\d)(\d{1,2})\s*[:.]\s*(\d{2})(?!\d)(?:\s*([ap])\.?\s*m\.?)?""")
    private val off = Regex("""\b(descanso|desc|libre|vacaciones|off|festivo)\b""")

    fun rows(cells: List<Cell>): List<String> {
        val lines = mutableListOf<MutableList<Cell>>()
        for (cell in cells.sortedBy { it.y }) {
            val first = lines.lastOrNull()?.first()
            if (first == null || cell.y - first.y > minOf(first.height, cell.height) * 0.6)
                lines.add(mutableListOf())
            lines.last().add(cell)
        }
        return lines.map { line -> line.sortedBy { it.x }.joinToString(" ") { it.text } }
    }

    private fun date(text: String, today: LocalDate): LocalDate? {
        val match = numeric.find(text) ?: named.find(text)
        if (match == null) {
            val week = weekday.find(text) ?: return null
            val day = week.groupValues[2].toInt()
            val index = "lun mar mie jue vie sab dom".split(" ").indexOf(week.groupValues[1]) + 1
            return (-6L..21L).map(today::plusDays).singleOrNull {
                it.dayOfMonth == day && it.dayOfWeek.value == index
            }
        }
        val (day, month, year) = match.destructured
        val m = month.toIntOrNull() ?: (months.indexOf(month) + 1)
        val years = if (year.isEmpty()) (today.year-1..today.year+1).toList()
            else listOf(if (year.length == 2) 2000 + year.toInt() else year.toInt())
        return years.mapNotNull { runCatching { LocalDate.of(it, m, day.toInt()) }.getOrNull() }
            .minByOrNull { abs(DAYS.between(today, it)) }
    }

    fun parse(lines: List<String>, today: LocalDate, lead: Int): List<Draft> {
        val drafts = lines.mapNotNull { raw ->
            val text = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("""\p{M}"""), "")
            val day = date(text, today)
            val rest = off.containsMatchIn(text)
            val times = clock.findAll(text).map {
                val (h, m, ampm) = it.destructured
                val hour = h.toInt()
                val value = when {
                    ampm.isEmpty() -> hour
                    hour !in 1..12 -> -1
                    else -> hour % 12 + if (ampm == "p") 12 else 0
                }
                runCatching { LocalTime.of(value, m.toInt()) }.getOrNull()
            }.toList()
            if (day == null && !rest && times.isEmpty()) return@mapNotNull null
            val valid = !rest && null !in times && (times.size == 1 || times.size % 2 == 0)
            val pair = if (valid) times.chunked(2).minByOrNull { it.first()!! } else null
            Draft(raw, day, pair?.first(), pair?.getOrNull(1), rest && times.isEmpty(), lead)
        }
        return drafts.groupBy { it.date }.flatMap { (date, rows) ->
            if (date == null || rows.size == 1) rows
            else {
                val picked = if (rows.all { it.start != null }) rows.minBy { it.start!! }
                    else Draft(date = date, rest = rows.all { it.rest }, lead = lead)
                listOf(picked.copy(source = rows.joinToString("\n") { it.source }))
            }
        }
    }
}
