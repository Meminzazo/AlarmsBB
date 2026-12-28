package com.meminzazo.alarmsbb

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import com.meminzazo.alarmsbb.alarm.handleAlarmKey
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingWorkPolicy
import com.meminzazo.alarmsbb.data.worker.Reminders
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import com.meminzazo.alarmsbb.presentation.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<ScheduleViewModel>()
    @Inject lateinit var repo: ScheduleRepository

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleAlarmKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        handleAlarmKey(event) || super.onKeyUp(keyCode, event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            Reminders.week(applicationContext, repo.settings.first(), ExistingWorkPolicy.KEEP)
        }
        if (savedInstanceState == null && intent.action == Intent.ACTION_SEND &&
            intent.type?.startsWith("image/") == true) {
            val uri = runCatching { IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) }.getOrNull()
            if (uri != null && uri.scheme == "content") model.read(uri)
            else model.message.value = "Imagen compartida no disponible."
        }
        setContent { ScheduleScreen(model) }
    }
}
