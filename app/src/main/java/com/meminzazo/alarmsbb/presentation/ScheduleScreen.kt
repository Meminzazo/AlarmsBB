package com.meminzazo.alarmsbb.presentation

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.meminzazo.alarmsbb.domain.model.*
import android.content.Context
import androidx.core.content.edit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.*
import androidx.lifecycle.compose.*
import com.meminzazo.alarmsbb.alarm.AlarmScheduler
import com.meminzazo.alarmsbb.alarm.RingService
import com.meminzazo.alarmsbb.ClockActivity
import androidx.activity.compose.BackHandler

@Composable
fun ScheduleScreen(model: ScheduleViewModel) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFA8BDFF), onPrimary = Color(0xFF062563),
        background = Color.Black, surface = Color(0xFF19191C),
        surfaceContainer = Color(0xFF25262B), secondaryContainer = Color(0xFF253861)
    ) else lightColorScheme(
        primary = Color(0xFF315CCC), onPrimary = Color.White,
        background = Color(0xFFF3F3F7), surface = Color.White,
        surfaceContainer = Color(0xFFF0F2F9), secondaryContainer = Color(0xFFDFE8FF)
    )
    val context = LocalContext.current
    val ringing by RingService.ringing.collectAsStateWithLifecycle()
    val editing by model.editing.collectAsStateWithLifecycle()
    val defaults by model.defaults.collectAsStateWithLifecycle()
    val editingDefaults by model.editingDefaults.collectAsStateWithLifecycle()
    val alarms by model.alarms.collectAsStateWithLifecycle()
    val rows by model.draft.collectAsStateWithLifecycle()
    val days by model.days.collectAsStateWithLifecycle()
    val prefs by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var updateRequest by remember { mutableIntStateOf(0) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val agendaState = rememberLazyListState()
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(model::read) }
    val setup = remember(context) { context.getSharedPreferences("alarm_setup", Context.MODE_PRIVATE) }
    var access by remember { mutableStateOf(AlarmScheduler.access(context)) }
    var showSetup by rememberSaveable {
        mutableStateOf(access.showSetup(setup.getBoolean("seen", false), samsungDevice))
    }
    fun refresh() {
        access = AlarmScheduler.access(context)
        model.restore()
    }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose {}
    }
    val inEditor = editing != null || rows != null || editingDefaults != null
    fun cancelEditor() {
        model.editing.value = null
        model.editingDefaults.value = null
        model.draft.value = null
    }
    BackHandler(enabled = inEditor || settingsOpen) {
        if (!busy) {
            if (inEditor) cancelEditor() else settingsOpen = false
        }
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); model.message.value = null }
    }
    MaterialTheme(colorScheme = scheme) {
        if (showSetup && ringing == null) AlarmSetup(access, ::refresh) {
            setup.edit { putBoolean("seen", true) }
            showSetup = false
        }
        UpdatePrompt(updateRequest, canShow = !showSetup && ringing == null &&
            !inEditor && !busy)
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { insets ->
            Box(Modifier.padding(insets).imePadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (settingsOpen || inEditor) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton({
                                if (inEditor) cancelEditor() else settingsOpen = false
                            }, enabled = !busy) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                            val title = when {
                                editingDefaults != null -> "Ajustes generales"
                                rows != null -> "Revisar horario"
                                editing?.isWork() == true -> "Alarma de trabajo"
                                editing != null && alarms.none { it.id == editing?.id } -> "Nueva alarma"
                                editing != null -> "Editar alarma"
                                else -> "Ajustes"
                            }
                            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    ringing?.let { current ->
                        Button({ context.startActivity(Intent(context, ClockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) },
                            Modifier.fillMaxWidth()) { Text("Alarma sonando · ${current.label} · Ver controles") }
                    }
                    val draft = rows
                    val editor = editing
                    val profile = defaults
                    val defaultsDraft = editingDefaults
                    when {
                        busy || profile == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        defaultsDraft != null -> DefaultsEditor(defaultsDraft, model)
                        editor != null -> key(editor.id) {
                            AlarmEditor(editor, alarms.find { it.id == editor.id }, model, profile,
                                days.find { Alarm.key(it.date) == editor.id })
                        }
                        draft != null -> Review(draft, days, prefs.lead, model)
                        settingsOpen -> Preferences(prefs, model::configure, { showSetup = true }, { updateRequest++ }) {
                            model.editingDefaults.value = profile
                        }
                        else -> Agenda(days, alarms, model, prefs.lead, access, agendaState,
                            openSetup = { showSetup = true }, openSettings = { settingsOpen = true }) {
                            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                        }
                    }
                }
            }
        }
    }
}
