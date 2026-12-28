package com.meminzazo.alarmsbb.domain.model

import java.time.*

data class Settings(val lead: Int = 120, val notice: String = "20:00", val weekly: Int = 5, val personName: String = "")

data class Shift(
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime? = null,
    val lead: Int = 120,
    val sent: Boolean = false,
    val movedFrom: LocalDate? = null
) {
    val alarm get() = start?.let { date.atTime(it).minusMinutes(lead.toLong()) }

    // The wake-up immediately preceding this shift may fall on the previous day.
    fun withWakeTime(time: LocalTime): Shift? {
        val entry = start ?: return null
        val minutes = (entry.toSecondOfDay() - time.toSecondOfDay()) / 60
        return copy(lead = Math.floorMod(minutes, 24 * 60))
    }

    fun upcoming(now: LocalDateTime) = alarm?.isAfter(now) ?: (date >= now.toLocalDate())

    fun merge(previous: Shift?) = copy(sent = previous?.sent == true && previous.alarm == alarm)
}

data class Draft(
    val source: String = "",
    val date: LocalDate? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val rest: Boolean = false,
    val lead: Int = 120,
    val originalDate: LocalDate? = null
) {
    fun shift(): Shift? {
        if (date == null || (!rest && start == null)) return null
        val origin = originalDate?.takeIf { it != date }
        return if (rest) Shift(date, null, lead = lead, movedFrom = origin)
            else Shift(date, start, end, lead, movedFrom = origin)
    }
}
