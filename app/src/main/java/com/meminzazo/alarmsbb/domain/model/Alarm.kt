package com.meminzazo.alarmsbb.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.*
import java.util.UUID

@Entity
data class Alarm(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val label: String = "Alarma",
    val date: String,
    val time: String,
    val weekdays: String = "", // ISO day numbers, empty for a single date
    val enabled: Boolean = true,
    val tone: String = "",
    val background: String = "",
    val volume: Int = 85,
    val gradual: Boolean = true,
    val vibration: Int = 1,
    val interval: Int = 5,
    val limit: Int = 3,
    val snoozes: Int = 0,
    val trigger: Long = 0
) {
    fun isWork() = id.startsWith("work:")
    fun next(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Alarm {
        if (!enabled) return copy(trigger = 0, snoozes = 0)
        val today = now.atZone(zone).toLocalDate()
        val dates = if (weekdays.isEmpty()) listOf(LocalDate.parse(date))
            else (0L..7L).map(today::plusDays).filter { it.dayOfWeek.value.toString() in weekdays }
        val at = dates.firstNotNullOfOrNull {
            it.atTime(LocalTime.parse(time)).atZone(zone).toInstant().takeIf { candidate -> candidate > now }
        }
        return copy(trigger = at?.toEpochMilli() ?: 0, enabled = at != null, snoozes = 0)
    }

    fun afterRing(now: Instant, zone: ZoneId = ZoneId.systemDefault()) =
        if (weekdays.isEmpty()) copy(enabled = false, trigger = 0, snoozes = 0)
        else next(maxOf(now, Instant.ofEpochMilli(trigger)), zone)

    fun snooze(now: Instant): Alarm? = if (snoozes >= limit) null else
        copy(enabled = true, trigger = now.plusSeconds(interval * 60L).toEpochMilli(), snoozes = snoozes + 1)

    companion object {
        fun key(date: LocalDate) = "work:$date"

        fun fromShift(shift: Shift, previous: Alarm?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Alarm? {
            val wake = shift.alarm ?: return null
            val date = wake.toLocalDate().toString()
            val time = wake.toLocalTime().toString()
            val title = "Trabajo · Entrada ${shift.start}"
            if (previous != null && previous.date == date && previous.time == time)
                return previous.copy(label = title)
            val base = previous ?: Alarm(id = key(shift.date), date = date, time = time)
            return base.copy(label = title, date = date, time = time, enabled = true).next(now, zone)
        }
    }
}
