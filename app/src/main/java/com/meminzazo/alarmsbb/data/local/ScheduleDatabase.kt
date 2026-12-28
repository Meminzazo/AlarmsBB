package com.meminzazo.alarmsbb.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.domain.model.Shift
import kotlinx.coroutines.flow.Flow
import java.time.*

@Entity
data class DayEntity(
    @PrimaryKey val day: String, val start: String?, val finish: String?,
    val lead: Int, val sent: Boolean
) {
    fun shift() = Shift(LocalDate.parse(day), start?.let { LocalTime.parse(it) },
        finish?.let { LocalTime.parse(it) }, lead, sent)
}

fun Shift.entity() = DayEntity(date.toString(), start?.toString(), end?.toString(), lead, sent)

@Dao
interface DayDao {
    @Query("SELECT * FROM DayEntity ORDER BY day")
    fun observe(): Flow<List<DayEntity>>

    @Query("SELECT * FROM DayEntity WHERE day = :day")
    suspend fun find(day: String): DayEntity?

    @Upsert
    suspend fun save(days: List<DayEntity>)
}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM Alarm ORDER BY time")
    fun observe(): Flow<List<Alarm>>

    @Query("SELECT * FROM Alarm WHERE id = :id")
    suspend fun find(id: String): Alarm?

    @Upsert
    suspend fun save(alarm: Alarm)

    @Query("DELETE FROM Alarm WHERE id = :id")
    suspend fun remove(id: String)
}

val upgradeAlarms = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE Alarm (
            id TEXT NOT NULL PRIMARY KEY, label TEXT NOT NULL, date TEXT NOT NULL,
            time TEXT NOT NULL, weekdays TEXT NOT NULL, enabled INTEGER NOT NULL,
            tone TEXT NOT NULL, background TEXT NOT NULL, volume INTEGER NOT NULL,
            gradual INTEGER NOT NULL, vibration INTEGER NOT NULL, interval INTEGER NOT NULL,
            `limit` INTEGER NOT NULL, snoozes INTEGER NOT NULL, trigger INTEGER NOT NULL
        )""")
    }
}

@Database(entities = [DayEntity::class, Alarm::class], version = 2, exportSchema = false)
abstract class ScheduleDatabase : RoomDatabase() {
    abstract fun alarms(): AlarmDao
    abstract fun days(): DayDao
}
