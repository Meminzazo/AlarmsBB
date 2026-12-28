package com.meminzazo.alarmsbb.data.repository

import android.content.Context
import com.meminzazo.alarmsbb.alarm.AlarmScheduler
import java.time.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import com.meminzazo.alarmsbb.data.local.*
import com.meminzazo.alarmsbb.data.worker.Reminders
import com.meminzazo.alarmsbb.domain.model.*
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import javax.inject.*

private val Context.options by preferencesDataStore("preferences")
private val lead = intPreferencesKey("lead")
private val notice = stringPreferencesKey("notice")
private val personName = stringPreferencesKey("person_name")
private val weekly = intPreferencesKey("weekly")

@Singleton
class LocalSchedule @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: ScheduleDatabase,
    private val scheduler: AlarmScheduler
) : ScheduleRepository {
    private val dao = db.days()
    override val days = dao.observe().map { list -> list.map { it.shift() } }
    override val settings = context.options.data.map {
        Settings(it[lead] ?: 120, it[notice] ?: "20:00", it[weekly] ?: 5, it[personName].orEmpty())
    }

    private val clock = db.alarms()
    private val mutex = Mutex()
    override val alarms = clock.observe()

    override suspend fun save(rows: List<Shift>) = mutex.withLock {
        val now = Instant.now()
        val changes = db.withTransaction {
            dao.save(rows.map { it.merge(dao.find(it.date.toString())?.shift()).entity() })
            rows.associate { shift ->
                val id = Alarm.key(shift.date)
                val alarm = Alarm.fromShift(shift, clock.find(id), now)
                if (alarm == null) clock.remove(id) else clock.save(alarm)
                id to alarm
            }
        }
        changes.forEach { (id, alarm) -> scheduler.apply(id, alarm) }
    }

    override suspend fun configure(options: Settings) {
        context.options.edit {
            it[lead] = options.lead
            it[notice] = options.notice
            it[weekly] = options.weekly
            it[personName] = options.personName
        }
        Reminders.week(context, options)
    }

    private suspend fun store(alarm: Alarm) {
        clock.save(alarm)
        scheduler.apply(alarm.id, alarm)
    }

    override suspend fun put(alarm: Alarm) = mutex.withLock {
        store(alarm.next(Instant.now()))
    }

    override suspend fun delete(id: String) = mutex.withLock {
        require(!id.startsWith("work:"))
        clock.remove(id)
        scheduler.apply(id, null)
    }

    override suspend fun restore() = mutex.withLock {
        val now = Instant.now()
        // Convert schedules from v1 once. Leave alarms already handed to the old Clock disabled.
        for (shift in days.first().filter { it.date >= LocalDate.now() && it.start != null }) {
            if (clock.find(Alarm.key(shift.date)) == null) {
                Reminders.cancel(context, shift.date.toString())
                val alarm = Alarm.fromShift(shift, null, now) ?: continue
                clock.save(if (shift.sent) alarm.copy(enabled = false, trigger = 0) else alarm)
            }
        }
        for (alarm in alarms.first().filter { it.enabled }) {
            val remaining = alarm.trigger - now.toEpochMilli()
            val updated = when {
                remaining in -60000L..0L -> alarm
                alarm.snoozes > 0 && remaining > 0 -> alarm
                else -> alarm.next(now)
            }
            if (updated != alarm) clock.save(updated)
            scheduler.apply(updated.id, updated)
        }
    }

    override suspend fun take(id: String, trigger: Long): Alarm? = mutex.withLock {
        val alarm = clock.find(id) ?: return@withLock null
        val now = Instant.now()
        if (!alarm.enabled || alarm.trigger != trigger || trigger > now.toEpochMilli() + 1000) return@withLock null
        store(alarm.afterRing(now))
        alarm
    }

    override suspend fun postpone(alarm: Alarm): Boolean = mutex.withLock {
        val next = alarm.snooze(Instant.now()) ?: return@withLock false
        if (!AlarmScheduler.available(context)) return@withLock false
        val saved = clock.find(alarm.id) ?: return@withLock false
        if (saved != alarm.afterRing(Instant.ofEpochMilli(alarm.trigger))) return@withLock false
        store(next)
        true
    }
}
