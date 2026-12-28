package com.meminzazo.alarmsbb.alarm

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import com.meminzazo.alarmsbb.domain.model.AlarmAccess
import com.meminzazo.alarmsbb.MainActivity
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import javax.inject.Inject

class AlarmScheduler @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    fun apply(id: String, alarm: Alarm?) {
        val intent = Intent(context, RingService::class.java)
            .setData(Uri.Builder().scheme("alarmsbb").authority("ring").appendPath(id).build())
            .setAction(RingService.RING).putExtra("trigger", alarm?.trigger ?: 0L)
        val fire = PendingIntent.getForegroundService(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (alarm == null || !alarm.enabled || alarm.trigger <= 0 || !available(context)) {
            manager.cancel(fire)
            return
        }
        val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(alarm.trigger, show), fire)
    }

    companion object {
        const val CHANNEL = "alarm_ring"
        fun exact(context: Context) = Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

        fun notifications(context: Context): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Despertador",
                NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            })
            return nm.areNotificationsEnabled() &&
                nm.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
        }
        fun access(context: Context) = AlarmAccess(
            notifications = notifications(context),
            exact = exact(context),
            fullScreen = fullScreen(context),
            restricted = context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
            batteryExempt = context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
        )

        fun available(context: Context) = exact(context) && notifications(context)
        fun fullScreen(context: Context) = Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }
}

@AndroidEntryPoint
class RestoreReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: ScheduleRepository
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> Unit
            else -> return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repository.restore()
            } catch (e: Exception) {
                android.util.Log.e("AlarmsBB", "No se pudieron recuperar las alarmas", e)
            } finally {
                result.finish()
            }
        }
    }
}
