package com.meminzazo.alarmsbb.di

import android.content.Context
import androidx.room.Room
import com.meminzazo.alarmsbb.data.local.ScheduleDatabase
import com.meminzazo.alarmsbb.data.local.upgradeAlarms
import com.meminzazo.alarmsbb.data.local.addAlarmDefaults
import com.meminzazo.alarmsbb.data.repository.LocalSchedule
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import dagger.*
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context) =
        Room.databaseBuilder(context, ScheduleDatabase::class.java, "schedule.db")
            .addMigrations(upgradeAlarms, addAlarmDefaults).build()

    @Provides
    fun repository(local: LocalSchedule): ScheduleRepository = local
}
