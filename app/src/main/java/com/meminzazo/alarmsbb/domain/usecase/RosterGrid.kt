package com.meminzazo.alarmsbb.domain.usecase

import kotlin.math.abs

/** Coordinates are relative to the original image. Right and bottom are exclusive. */
internal data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

internal data class DaySpan(val days: IntRange, val area: Area)

internal class RosterGrid private constructor(
    private val columns: List<Int>,
    private val rows: List<Int>,
    private val dark: (Int, Int) -> Boolean
) {
    val names = rows.drop(1).zipWithNext { top, bottom -> Area(columns[0], top, columns[1], bottom) }
    val dates = (2..8).map { Area(columns[it], (rows[0] + rows[1]) / 2, columns[it + 1], rows[1]) }

    fun spans(person: Int): List<DaySpan> {
        val row = names[person]
        // A merged rest cell has no vertical rule between the affected days.
        val starts = (1..6).filter { day ->
            val x = columns[day + 2]
            (x - 1..x + 1).any { edge ->
                (row.top until row.bottom).count { dark(edge, it) } >= row.height * 0.65
            }
        }
        return (listOf(0) + starts + 7).zipWithNext { first, next ->
            DaySpan(first until next, Area(columns[first + 2], row.top, columns[next + 2], row.bottom))
        }
    }

    companion object {
        private fun centers(range: IntRange, matches: (Int) -> Boolean): List<Int> {
            val lines = mutableListOf<Int>()
            var start = -1
            for (position in range) {
                if (matches(position)) {
                    if (start < 0) start = position
                } else if (start >= 0) {
                    lines.add((start + position - 1) / 2)
                    start = -1
                }
            }
            if (start >= 0) lines.add((start + range.last) / 2)
            return lines
        }

        fun locate(width: Int, height: Int, dark: (Int, Int) -> Boolean): RosterGrid? {
            val lengths = IntArray(height) { y -> (0 until width).count { x -> dark(x, y) } }
            val longest = lengths.maxOrNull() ?: return null
            if (longest < width * 0.4) return null
            val lines = centers(lengths.indices) { lengths[it] >= longest * 0.86 }
            for (index in 0 until lines.size - 2) {
                val top = lines[index]
                val bottom = lines[index + 1]
                if (bottom - top < 12) continue
                val edges = centers(0 until width) { x ->
                    (top until bottom).count { dark(x, it) } >= (bottom - top) * 0.82
                }
                // Collaborator, Entrada/Salida, seven weekdays, Total de Horas.
                val columns = edges.windowed(11).firstOrNull { boundaries ->
                    val step = (boundaries[9] - boundaries[2]) / 7.0
                    step >= 15 && boundaries[1] - boundaries[0] > step * 1.3 &&
                        (2..8).all { abs(boundaries[it + 1] - boundaries[it] - step) < step * 0.14 }
                } ?: continue
                val rows = lines.drop(index)
                if (rows.drop(1).zipWithNext().all { (a, b) -> b - a >= 12 })
                    return RosterGrid(columns, rows, dark)
            }
            return null
        }
    }
}
