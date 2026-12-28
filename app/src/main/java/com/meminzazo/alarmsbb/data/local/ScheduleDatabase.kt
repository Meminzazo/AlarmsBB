package com.meminzazo.alarmsbb.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.domain.model.AlarmProfile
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

    @Query("DELETE FROM DayEntity WHERE day = :day")
    suspend fun remove(day: String)

    @Query("""DELETE FROM DayEntity WHERE day < :today AND NOT EXISTS
        (SELECT 1 FROM Alarm WHERE id = 'work:' || DayEntity.day)""")
    suspend fun removePastDays(today: String)

    @Upsert
    suspend fun save(days: List<DayEntity>)
}

@Entity
data class AlarmDefaults(@Embedded val profile: AlarmProfile, @PrimaryKey val id: Int = 1)

@Dao
interface AlarmDao {
    @Query("SELECT * FROM AlarmDefaults WHERE id = 1")
    fun observeDefaults(): Flow<AlarmDefaults?>

    @Query("SELECT * FROM AlarmDefaults WHERE id = 1")
    suspend fun defaults(): AlarmDefaults?

    @Upsert
    suspend fun saveDefaults(defaults: AlarmDefaults)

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

val addAlarmDefaults = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE AlarmDefaults (
            id INTEGER NOT NULL PRIMARY KEY, tone TEXT NOT NULL, background TEXT NOT NULL,
            volume INTEGER NOT NULL, gradual INTEGER NOT NULL, vibration INTEGER NOT NULL,
            interval INTEGER NOT NULL, `limit` INTEGER NOT NULL
        )""")
        db.execSQL("ALTER TABLE Alarm ADD COLUMN useDefaults INTEGER NOT NULL DEFAULT 1")
        // Only the exact factory values of v2 should follow the new shared settings.
        db.execSQL("""UPDATE Alarm SET useDefaults = 0 WHERE
            tone <> '' OR background <> '' OR volume <> 85 OR gradual <> 1
            OR vibration <> 1 OR interval <> 5 OR `limit` <> 3""")
    }
}

@Database(entities = [DayEntity::class, Alarm::class, AlarmDefaults::class], version = 3, exportSchema = false)
abstract class ScheduleDatabase : RoomDatabase() {
    abstract fun alarms(): AlarmDao
    abstract fun days(): DayDao
}
