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
            (row.top until row.bottom).count { y ->
                (x - 1..x + 1).any { dark(it, y) }
            } >= row.height * 0.60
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
            if (longest == 0 || longest < width * 0.4) return null
            // A full row boundary crosses the name column. Half-row rules never do.
            val reference = lengths.indexOf(longest)
            val left = (0 until width).first { dark(it, reference) }
            val right = (width - 1 downTo 0).first { dark(it, reference) }
            val nameSample = left until left + longest / 7
            val lines = centers(lengths.indices) { y ->
                lengths[y] >= longest * 0.68 &&
                    nameSample.count { dark(it, y) } >= nameSample.count() * 0.65
            }
            for (index in 0 until lines.size - 2) {
                val top = lines[index]
                val bottom = lines[index + 1]
                if (bottom - top < 12) continue
                val edges = centers(0 until width) { x ->
                    (top until bottom).count { dark(x, it) } >= (bottom - top) * 0.70
                }
                // The outer frame may be cropped. Require all seven day columns
                // and the divider between names and Entrada/Salida, never the total.
                val inner = edges.windowed(9).firstOrNull { boundaries ->
                    val step = (boundaries[8] - boundaries[1]) / 7.0
                    step >= 15 && boundaries[0] - left > step * 1.3 && right - boundaries[8] > step * 0.4 &&
                        (1..7).all { abs(boundaries[it + 1] - boundaries[it] - step) < step * 0.14 }
                } ?: continue
                val first = edges.lastOrNull { it < inner.first() } ?: left
                val rows = lines.drop(index)
                if (inner.first() - first >= 12 && rows.drop(1).zipWithNext().all { (a, b) -> b - a >= 12 })
                    return RosterGrid(listOf(first) + inner, rows, dark)
            }
            return null
        }
    }
}
