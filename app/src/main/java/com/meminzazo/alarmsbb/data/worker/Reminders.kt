package com.meminzazo.alarmsbb.data.worker

import android.app.*
import android.content.*
import androidx.work.*
import com.meminzazo.alarmsbb.*
import com.meminzazo.alarmsbb.domain.model.*
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import dagger.hilt.*
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.*
import java.time.temporal.TemporalAdjusters

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderDependencies {
    fun repository(): ScheduleRepository
}

object Reminders {
    const val CHANNEL = "schedule"
    private const val WEEK = "weekly"

    fun enabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Turnos y horarios",
            NotificationManager.IMPORTANCE_HIGH))
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun cancel(context: Context, key: String) {
        WorkManager.getInstance(context).cancelUniqueWork(key)
        context.getSystemService(NotificationManager::class.java).cancel(key, 1)
    }

    private fun enqueue(context: Context, key: String, at: LocalDateTime, policy: ExistingWorkPolicy) {
        val delay = Duration.between(Instant.now(), at.atZone(ZoneId.systemDefault()).toInstant())
        val work = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(workDataOf("key" to key))
            .setInitialDelay(delay.coerceAtLeast(Duration.ZERO)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(key, policy, work)
    }

    fun week(context: Context, options: Settings, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        if (options.weekly == 0) return cancel(context, WEEK)
        val now = LocalDateTime.now()
        val at = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(options.weekly)))
            .atTime(LocalTime.parse(options.notice))
        enqueue(context, WEEK, if (at > now) at else at.plusWeeks(1), policy)
    }

    fun notify(context: Context) {
        if (!enabled(context)) return
        val action = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Importa tu próximo horario")
            .setContentText("Elige la imagen de tu semana")
            .setContentIntent(action).setAutoCancel(true).build()
        context.getSystemService(NotificationManager::class.java).notify(WEEK, 1, notification)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = EntryPoints.get(applicationContext, ReminderDependencies::class.java).repository()
        val key = inputData.getString("key") ?: return Result.failure()
        val settings = repo.settings.first()
        val now = LocalDateTime.now()
        if (key == "weekly") {
            if (settings.weekly == now.dayOfWeek.value) Reminders.notify(applicationContext)
            if (settings.weekly != 0) Reminders.week(applicationContext, settings, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }
}
