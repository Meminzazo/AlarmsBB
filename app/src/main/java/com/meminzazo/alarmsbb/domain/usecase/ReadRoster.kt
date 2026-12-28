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
    private val rest = setOf("descanso", "vacaciones", "libre", "festivo", "desc")

    private fun clean(value: String) = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("""[\p{M}\s]"""), "").replace('–', '-').replace('—', '-')

    private fun name(value: String) = clean(value).filter(Char::isLetter)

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
        val (h, m) = time.matchEntire(clean(raw).replace('o', '0'))?.destructured ?: return null
        return runCatching { LocalTime.of(h.toInt(), m.toInt()) }.getOrNull()
    }

    suspend fun read(grid: RosterGrid, lead: Int, personName: String, recognize: suspend (List<Area>) -> List<String>): List<Draft> {
        val target = name(personName)
        if (target.isEmpty()) throw RosterIssue("Guarda tu nombre en Ajustes antes de importar una tabla compartida.")
        val names = recognize(grid.names)
        val person = names.indices.singleOrNull { name(names[it]) == target }
            ?: throw RosterIssue("No pude identificar una única fila de $personName. Incluye la columna de nombres completa.")
        val spans = grid.spans(person)
        val cells = spans.flatMap { span ->
            val area = span.area
            val middle = (area.top + area.bottom) / 2
            listOf(area.copy(bottom = middle), area.copy(top = middle))
        }
        val values = recognize(grid.dates + cells)
        val dates = values.take(7).map(::parseDate)
        val mondays = dates.mapIndexedNotNull { index, day -> day?.minusDays(index.toLong()) }
        val monday = mondays.distinct().singleOrNull()
        if (mondays.size < 2 || monday == null || monday.dayOfWeek != DayOfWeek.MONDAY)
            throw RosterIssue("No pude verificar la semana. Incluye las fechas de lunes a domingo en la captura.")

        // A single day off also uses both halves of a row. Read it again as one cell.
        val unresolved = spans.indices.filter { i ->
            spans[i].days.count() > 1 || parseTime(values[7 + i * 2]) == null
        }
        val labels = if (unresolved.isEmpty()) emptyMap() else
            unresolved.zip(recognize(unresolved.map { spans[it].area })).toMap()

        return spans.flatMapIndexed { i, span ->
            val start = values[7 + i * 2]
            val end = values[8 + i * 2]
            val label = labels[i].orEmpty()
            val isRest = clean(label).trim('.') in rest && parseTime(start) == null && parseTime(end) == null
            val entry = if (span.days.count() == 1 && !isRest) parseTime(start) else null
            val exit = if (entry != null) parseTime(end) else null
            val detail = when {
                isRest -> "Descanso"
                entry == null -> "Revisa la entrada"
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
