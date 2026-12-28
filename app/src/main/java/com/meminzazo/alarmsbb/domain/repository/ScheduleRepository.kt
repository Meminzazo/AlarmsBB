package com.meminzazo.alarmsbb.domain.repository

import com.meminzazo.alarmsbb.domain.model.*
import kotlinx.coroutines.flow.Flow

interface ScheduleRepository {
    val days: Flow<List<Shift>>
    val settings: Flow<Settings>
    suspend fun save(rows: List<Shift>)
    suspend fun configure(options: Settings)
    val alarms: Flow<List<Alarm>>
    suspend fun put(alarm: Alarm)
    suspend fun delete(id: String)
    suspend fun restore()
    suspend fun take(id: String, trigger: Long): Alarm?
    suspend fun postpone(alarm: Alarm): Boolean
}
