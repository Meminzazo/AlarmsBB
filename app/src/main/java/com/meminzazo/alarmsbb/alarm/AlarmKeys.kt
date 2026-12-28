package com.meminzazo.alarmsbb.alarm

import android.content.Context
import android.view.KeyEvent
import android.widget.Toast
import com.meminzazo.alarmsbb.domain.model.Alarm

internal enum class VolumeAction { SNOOZE, DISMISS, UNAVAILABLE, CONSUME }

internal fun volumeAction(alarm: Alarm?, key: Int, action: Int, repeats: Int): VolumeAction? = when {
    alarm == null -> null
    key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN -> null
    action != KeyEvent.ACTION_DOWN || repeats != 0 -> VolumeAction.CONSUME
    key == KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeAction.DISMISS
    alarm.snoozes >= alarm.profile.limit -> VolumeAction.UNAVAILABLE
    else -> VolumeAction.SNOOZE
}

internal fun Context.handleAlarmKey(event: KeyEvent): Boolean {
    val alarm = RingService.ringing.value ?: return false
    val command = when (volumeAction(alarm, event.keyCode, event.action, event.repeatCount)) {
        null -> return false
        VolumeAction.CONSUME -> return true
        VolumeAction.UNAVAILABLE -> {
            Toast.makeText(this, "No quedan repeticiones para posponer.", Toast.LENGTH_SHORT).show()
            return true
        }
        VolumeAction.SNOOZE -> RingService.SNOOZE
        VolumeAction.DISMISS -> RingService.DISMISS
    }
    startService(RingService.control(this, alarm, command))
    return true
}
