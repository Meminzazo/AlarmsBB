package com.meminzazo.alarmsbb.domain.usecase

import com.meminzazo.alarmsbb.domain.model.Draft
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek

class RosterIssue(val reason: String) : Exception(reason)

internal object ReadRoster {
    private val months = "ene feb mar abr may jun jul ago sep oct nov dic".split(" ")
    private val header = Regex("""(\d{1,2})[-/.]?([a-z]{3,10}|\d{1,2})[-/.]?(\d{4}|\d{2})""")
    private val time = Regex("""(\d{1,2})[:.](\d{2})""")
    private val compactTime = Regex("""(\d{2})(\d{2})""")

    private fun clean(value: String) = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("""[\p{M}\s]"""), "").replace('–', '-').replace('—', '-')

    private fun name(value: String) = clean(value).replace('0', 'o').filter(Char::isLetter)

    // Keep damaged time fragments for manual review, even if the other half is blank.
    private fun hasTimeHint(value: String): Boolean {
        val text = clean(value)
        if (parseTime(text) != null) return true
        return text.any(Char::isDigit) &&
            (text.none(Char::isLetter) || text.any { it in ":：;." } || text.length <= 4)
    }

    fun looksShared(lines: List<String>): Boolean {
        val text = clean(lines.joinToString(" "))
        return "colaborador" in text || "totaldehoras" in text ||
            ("entrada" in text && "salida" in text && "semana" in text) ||
            Regex("entrada").findAll(text).count() >= 2 ||
            listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
                .count { it in text } >= 3 && lines.any { line -> line.count { it == ':' } >= 3 } ||
            lines.any { header.findAll(clean(it)).count() >= 3 }
    }

    private fun parseDate(raw: String): LocalDate? {
        val (d, m, y) = header.matchEntire(clean(raw))?.destructured ?: return null
        val month = m.toIntOrNull() ?: (months.indexOf(m.take(3)) + 1)
        val year = if (y.length == 2) 2000 + y.toInt() else y.toInt()
        return runCatching { LocalDate.of(year, month, d.toInt()) }.getOrNull()
    }

    private fun parseTime(raw: String): LocalTime? {
        val digits = clean(raw).replace('o', '0').replace('l', '1').replace('i', '1')
            .replace('：', ':').replace(';', ':')
        val match = time.matchEntire(digits) ?: compactTime.matchEntire(digits) ?: return null
        val (h, m) = match.destructured
        return runCatching { LocalTime.of(h.toInt(), m.toInt()) }.getOrNull()
    }

    suspend fun read(
        grid: RosterGrid, lead: Int, personName: String,
        retry: (suspend (List<Area>) -> List<String>)? = null,
        recognize: suspend (List<Area>) -> List<String>
    ): List<Draft> {
        val target = name(personName)
        if (target.isEmpty()) throw RosterIssue("Guarda tu nombre en Ajustes antes de importar una tabla compartida.")
        fun matches(names: List<String>) = names.indices.filter { name(names[it]) == target }
        val first = matches(recognize(grid.names))
        val candidates = if (first.isEmpty() && retry != null) matches(retry(grid.names)) else first
        val person = candidates.singleOrNull()
            ?: throw RosterIssue("No pude identificar una única fila de $personName. Incluye la columna de nombres completa.")
        val spans = grid.spans(person)
        val cells = spans.flatMap { span ->
            val area = span.area
            val middle = (area.top + area.bottom) / 2
            listOf(area.copy(bottom = middle), area.copy(top = middle))
        }
        val areas = grid.dates + cells
        val values = recognize(areas).toMutableList()
        // Re-read only uncertain cells. Never use another person's hours to fill a gap.
        if (retry != null) {
            // A wrong year can still have the correct weekday. Require a fresh
            // reading of outliers and retain the final strict consistency check.
            val weeks = values.take(7).mapIndexed { day, raw -> parseDate(raw)?.minusDays(day.toLong()) }
            val votes = weeks.filterNotNull().filter { it.dayOfWeek == DayOfWeek.MONDAY }
                .groupingBy { it }.eachCount()
            val majority = votes.keys.singleOrNull { votes.getValue(it) > 7 / 2 }
            val uncertain = values.indices.filter { index ->
                if (index < 7) {
                    weeks[index]?.dayOfWeek != DayOfWeek.MONDAY ||
                        (if (majority != null) weeks[index] != majority else votes.size > 1)
                } else {
                    val span = spans[(index - 7) / 2]
                    span.days.count() == 1 && parseTime(values[index]) == null
                }
            }
            if (uncertain.isNotEmpty()) {
                val replacements = retry(uncertain.map { areas[it] })
                uncertain.forEachIndexed { slot, index ->
                    val text = replacements[slot]
                    val valid = if (index < 7) parseDate(text)?.dayOfWeek?.value == index + 1
                        else hasTimeHint(text)
                    if (valid) values[index] = text
                }
            }
        }
        val dates = values.take(7).map(::parseDate)
        val mondays = dates.mapIndexedNotNull { index, day -> day?.minusDays(index.toLong()) }
        val monday = mondays.distinct().singleOrNull()
        if (mondays.size < 2 || monday == null || monday.dayOfWeek != DayOfWeek.MONDAY)
            throw RosterIssue("No pude verificar la semana. Incluye las fechas de lunes a domingo en la captura.")

        // Check the whole cell before treating empty halves as time off. The
        // wording of a banner or vacation label is immaterial.
        val possibleRest = spans.indices.filter { i ->
            !hasTimeHint(values[7 + i * 2]) && !hasTimeHint(values[8 + i * 2])
        }
        val daysOff = if (possibleRest.isEmpty()) emptySet() else {
            val full = recognize(possibleRest.map { spans[it].area })
            possibleRest.filterIndexed { slot, _ -> !hasTimeHint(full[slot]) }.toSet()
        }

        return spans.flatMapIndexed { i, span ->
            val isRest = i in daysOff
            val single = span.days.count() == 1
            val entry = if (single) parseTime(values[7 + i * 2]) else null
            val exit = if (single) parseTime(values[8 + i * 2]) else null
            val detail = when {
                isRest -> "Descanso"
                entry == null && exit == null -> "Revisa la entrada y la salida"
                entry == null -> "Revisa la entrada · Salida $exit"
                exit == null -> "$entry · Revisa la salida"
                else -> "$entry – $exit"
            }
            span.days.map { day ->
                val note = if (dates[day] == null) " · Verifica la fecha calculada" else ""
                Draft("$personName · $detail$note", monday.plusDays(day.toLong()), entry, exit, isRest, lead)
            }
        }
    }
}
