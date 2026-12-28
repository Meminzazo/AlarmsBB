package com.meminzazo.alarmsbb.alarm

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.widget.Toast
import com.meminzazo.alarmsbb.ClockActivity
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@AndroidEntryPoint
class RingService : Service() {
    @Inject lateinit var repository: ScheduleRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commands = Channel<Pair<Int, Intent>>(Channel.UNLIMITED)
    private val queue = ArrayDeque<Alarm>()
    private val sound by lazy { AlarmSound(this, scope) }
    private var timeout: Job? = null
    private val wake by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmsBB:ring").apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        AlarmScheduler.notifications(this)
        scope.launch {
            for ((start, intent) in commands) {
                try {
                    val current = active.value
                    if (intent.action == RING) {
                        val id = intent.data?.lastPathSegment ?: continue
                        repository.take(id, intent.getLongExtra("trigger", 0))?.let { queue.addLast(it) }
                    } else if (current != null && intent.data == token(current)) {
                        if (intent.action == DISMISS ||
                            (intent.action == SNOOZE && repository.postpone(current))) {
                            timeout?.cancel()
                            sound.stop()
                            active.value = null
                            if (intent.action == DISMISS && current.isWork()) {
                                try {
                                    repository.dismiss(current)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    android.util.Log.e("AlarmsBB", "No se pudo retirar el turno completado", e)
                                }
                            }
                        } else {
                            Toast.makeText(this@RingService, "No se pudo posponer. Revisa los permisos.",
                                Toast.LENGTH_LONG).show()
                        }
                    }
                    if (active.value == null && queue.isNotEmpty()) play(queue.removeFirst())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("AlarmsBB", "Error al procesar el despertador", e)
                } finally {
                    if (active.value == null && queue.isEmpty()) stopSelfResult(start)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (active.value == null) {
            startForeground(1, builder().setContentTitle("Preparando alarma").setOnlyAlertOnce(true).build())
        }
        commands.trySend(startId to intent)
        return START_NOT_STICKY
    }

    private fun builder() = Notification.Builder(this, AlarmScheduler.CHANNEL)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setCategory(Notification.CATEGORY_ALARM)
        .setOngoing(true)

    private fun play(alarm: Alarm) {
        wake.acquire(11 * 60_000L)
        active.value = alarm
        val open = PendingIntent.getActivity(this, 0, Intent(this, ClockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = builder().setContentTitle(alarm.label)
            .setContentText(if (alarm.snoozes == 0) "Alarma · ${alarm.time}" else "Alarma pospuesta").setContentIntent(open)
        if (AlarmScheduler.fullScreen(this)) notification.setFullScreenIntent(open, true)
        fun action(command: String, label: String) {
            val target = PendingIntent.getService(this, 0, control(this, alarm, command), PendingIntent.FLAG_IMMUTABLE)
            notification.addAction(Notification.Action.Builder(null, label, target).build())
        }
        if (alarm.snoozes < alarm.profile.limit) action(SNOOZE, "Posponer ${alarm.profile.interval} min")
        action(DISMISS, "Apagar")
        startForeground(2, notification.build())
        timeout = scope.launch {
            delay(10 * 60_000L)
            startService(control(this@RingService, alarm, DISMISS))
        }
        sound.play(alarm)
    }

    override fun onDestroy() {
        active.value = null
        scope.cancel()
        sound.stop()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }

    companion object {
        const val RING = "com.meminzazo.alarmsbb.RING"
        const val DISMISS = "com.meminzazo.alarmsbb.DISMISS"
        const val SNOOZE = "com.meminzazo.alarmsbb.SNOOZE"
        private val active = MutableStateFlow<Alarm?>(null)
        val ringing = active.asStateFlow()

        private fun token(alarm: Alarm) = Uri.Builder().scheme("alarmsbb").authority("controls")
            .appendPath(alarm.id).appendPath(alarm.trigger.toString()).build()

        fun control(context: Context, alarm: Alarm, command: String) =
            Intent(context, RingService::class.java).setAction(command).setData(token(alarm))
    }
}
