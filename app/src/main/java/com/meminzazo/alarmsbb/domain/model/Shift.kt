package com.meminzazo.alarmsbb.domain.model

import java.time.*

data class Settings(val lead: Int = 120, val notice: String = "20:00", val weekly: Int = 5, val personName: String = "")

data class Shift(
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime? = null,
    val lead: Int = 120,
    val sent: Boolean = false
) {
    val alarm get() = start?.let { date.atTime(it).minusMinutes(lead.toLong()) }

    fun merge(previous: Shift?) = copy(sent = previous?.sent == true && previous.alarm == alarm)
}

data class Draft(
    val source: String = "",
    val date: LocalDate? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val rest: Boolean = false,
    val lead: Int = 120,
    val fixedDate: Boolean = false
) {
    fun shift(): Shift? {
        if (date == null || (!rest && start == null)) return null
        return if (rest) Shift(date, null, lead = lead) else Shift(date, start, end, lead)
    }
}
