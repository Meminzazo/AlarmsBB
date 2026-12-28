package com.meminzazo.alarmsbb.alarm

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.*
import com.meminzazo.alarmsbb.domain.model.Alarm
import kotlinx.coroutines.*

internal class AlarmSound(private val context: Context, private val scope: CoroutineScope) {
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes).build()
    @Suppress("DEPRECATION")
    private val vibrator = if (Build.VERSION.SDK_INT >= 31)
        context.getSystemService(VibratorManager::class.java).defaultVibrator
        else context.getSystemService(Vibrator::class.java)
    private var player: MediaPlayer? = null
    private var fade: Job? = null
    private var loading: Job? = null

    fun play(alarm: Alarm) {
        audio.requestAudioFocus(focus)
        if (alarm.profile.vibration != 0) vibrate(alarm.profile.vibration)
        val choices = listOfNotNull(
            alarm.profile.tone.takeIf { it.isNotBlank() }?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ).distinct().iterator()
        val volume = alarm.profile.volume / 100f
        fun attempt() {
            if (!choices.hasNext()) {
                vibrate(1)
                return
            }
            val uri = choices.next()
            val media = MediaPlayer()
            player = media
            fun failed() {
                if (player !== media) return
                fade?.cancel()
                media.release()
                player = null
                attempt()
            }
            media.setOnErrorListener { _, _, _ -> failed(); true }
            media.setOnPreparedListener {
                if (player !== media) return@setOnPreparedListener
                media.isLooping = true
                val initial = if (alarm.profile.gradual) volume / 10 else volume
                media.setVolume(initial, initial)
                media.start()
                if (alarm.profile.gradual) fade = scope.launch {
                    for (step in 1..30) {
                        delay(1000)
                        val level = initial + (volume - initial) * step / 30
                        media.setVolume(level, level)
                    }
                }
            }
            loading = scope.launch {
                try {
                    media.setAudioAttributes(attributes)
                    withContext(Dispatchers.IO) { media.setDataSource(context, uri) }
                    if (player === media) media.prepareAsync()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed()
                }
            }
        }
        attempt()
    }

    @Suppress("DEPRECATION")
    private fun vibrate(mode: Int) {
        val pattern = if (mode == 2) longArrayOf(0, 220, 160, 220, 900) else longArrayOf(0, 800, 800)
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), attributes)
    }

    fun stop() {
        loading?.cancel()
        fade?.cancel()
        player?.release()
        player = null
        vibrator.cancel()
        audio.abandonAudioFocusRequest(focus)
    }
}
