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
    private val ringingWork = mutableSetOf<String>()
    override val alarms = clock.observe()
    override val defaults = clock.observeDefaults().map { it?.profile ?: AlarmProfile() }

    override suspend fun saveDefaults(profile: AlarmProfile) = mutex.withLock {
        clock.saveDefaults(AlarmDefaults(profile))
    }

    override suspend fun save(rows: List<Shift>) = mutex.withLock {
        val now = Instant.now()
        val local = now.atZone(ZoneId.systemDefault()).toLocalDateTime()
        val upcoming = rows.filter { it.upcoming(local) }
        require(rows.none { it.movedFrom != null && !it.upcoming(local) })
        val changes = db.withTransaction {
            val pending = mutableMapOf<String, Alarm?>()
            for (shift in upcoming) {
                val id = Alarm.key(shift.date)
                val savedDay = dao.find(shift.date.toString())?.shift()
                var previous = clock.find(id)
                shift.movedFrom?.let { origin ->
                    val oldId = Alarm.key(origin)
                    // Never overwrite another shift, or leave both alarm IDs scheduled.
                    require(savedDay?.start == null && previous == null && upcoming.none { it.date == origin })
                    require(dao.find(origin.toString()) != null && oldId !in ringingWork)
                    val old = clock.find(oldId)
                    require(old == null || old.snoozes == 0)
                    previous = old?.copy(id = id)
                    clock.remove(oldId)
                    dao.remove(origin.toString())
                    pending[oldId] = null
                }
                dao.save(listOf(shift.merge(savedDay).entity()))
                val alarm = Alarm.fromShift(shift, previous, now)
                if (alarm == null) clock.remove(id) else clock.save(alarm)
                pending[id] = alarm
            }
            pending
        }
        changes.forEach { (id, alarm) -> scheduler.apply(id, alarm) }
    }

    override suspend fun changeWake(shift: Shift, edit: Alarm) = mutex.withLock {
        val now = Instant.now()
        val updated = db.withTransaction {
            require(edit.id == Alarm.key(shift.date) && edit.id !in ringingWork)
            require(dao.find(shift.date.toString())?.shift() == shift)
            val current = requireNotNull(clock.find(edit.id))
            val adjusted = requireNotNull(shift.withWakeTime(LocalTime.parse(edit.time)))
            val next = requireNotNull(Alarm.fromShift(adjusted, current, now))
            require(next.sameSchedule(edit) && next.enabled && next.trigger > now.toEpochMilli())
            dao.save(listOf(adjusted.merge(shift).entity()))
            next.withPreferencesFrom(edit).also { clock.save(it) }
        }
        scheduler.apply(edit.id, updated)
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

    override suspend fun updatePreferences(edit: Alarm) = mutex.withLock {
        val current = requireNotNull(clock.find(edit.id))
        clock.save(current.withPreferencesFrom(edit))
    }

    override suspend fun put(alarm: Alarm) = mutex.withLock {
        store(alarm.next(Instant.now()))
    }

    override suspend fun delete(id: String) = mutex.withLock {
        require(!id.startsWith("work:"))
        clock.remove(id)
        scheduler.apply(id, null)
    }

    private suspend fun removeWork(alarm: Alarm) {
        require(alarm.isWork())
        db.withTransaction {
            clock.remove(alarm.id)
            // The key is the shift date, even when the alarm rang the night before.
            dao.remove(alarm.id.removePrefix("work:"))
        }
        scheduler.apply(alarm.id, null)
    }

    override suspend fun dismiss(alarm: Alarm) = mutex.withLock {
        if (!alarm.isWork()) return@withLock
        ringingWork.remove(alarm.id)
        val saved = clock.find(alarm.id) ?: return@withLock
        if (saved.completedBy(alarm)) removeWork(saved)
    }

    override suspend fun restore() = mutex.withLock {
        val now = Instant.now()
        val local = now.atZone(ZoneId.systemDefault()).toLocalDateTime()
        dao.removePastDays(local.toLocalDate().toString())
        // Convert schedules from v1 once. Leave alarms already handed to the old Clock disabled.
        for (shift in days.first().filter { it.start != null }) {
            if (clock.find(Alarm.key(shift.date)) == null) {
                Reminders.cancel(context, shift.date.toString())
                if (!shift.upcoming(local)) {
                    dao.remove(shift.date.toString())
                    continue
                }
                val alarm = Alarm.fromShift(shift, null, now) ?: continue
                clock.save(if (shift.sent) alarm.copy(enabled = false, trigger = 0) else alarm)
            }
        }
        for (alarm in alarms.first()) {
            if (alarm.id in ringingWork) continue
            if (alarm.expiredWork(now)) {
                removeWork(alarm)
                continue
            }
            if (!alarm.enabled) continue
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
        // Keep the same settings for this ring and its snooze action.
        val active = if (alarm.useDefaults) alarm.resolved(clock.defaults()?.profile ?: AlarmProfile()) else alarm
        store(active.afterRing(now))
        if (active.isWork()) ringingWork.add(id)
        active
    }

    override suspend fun postpone(alarm: Alarm): Boolean = mutex.withLock {
        val next = alarm.snooze(Instant.now()) ?: return@withLock false
        if (!AlarmScheduler.available(context)) return@withLock false
        val saved = clock.find(alarm.id) ?: return@withLock false
        if (saved != alarm.afterRing(Instant.ofEpochMilli(alarm.trigger))) return@withLock false
        store(next)
        ringingWork.remove(alarm.id)
        true
    }
}
