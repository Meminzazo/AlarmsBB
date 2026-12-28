package com.meminzazo.alarmsbb.presentation

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.meminzazo.alarmsbb.domain.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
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
import kotlinx.coroutines.delay

@Composable
fun ScheduleScreen(model: ScheduleViewModel) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF95E6CE))
        else lightColorScheme(primary = Color(0xFF006B57), background = Color(0xFFF6F8F6),
            surfaceContainer = Color(0xFFE7F1ED), secondaryContainer = Color(0xFFB1F2DD))
    val context = LocalContext.current
    val ringing by RingService.ringing.collectAsStateWithLifecycle()
    val editing by model.editing.collectAsStateWithLifecycle()
    val alarms by model.alarms.collectAsStateWithLifecycle()
    val rows by model.draft.collectAsStateWithLifecycle()
    val days by model.days.collectAsStateWithLifecycle()
    val prefs by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var updateRequest by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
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
    BackHandler(enabled = editing != null || rows != null || tab != 0) {
        if (!busy) when {
            editing != null -> model.editing.value = null
            rows != null -> model.draft.value = null
            else -> tab = 0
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
            rows == null && editing == null && !busy)
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
            if (rows == null && editing == null) NavigationBar {
                val icons = listOf(Icons.Default.Alarm, Icons.Default.History, Icons.Default.Settings)
                listOf("Inicio", "Historial", "Ajustes").forEachIndexed { i, name ->
                    NavigationBarItem(tab == i, { tab = i }, { Icon(icons[i], null) }, label = { Text(name) })
                }
            }
        }) { insets ->
            Box(Modifier.padding(insets).imePadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 620.dp).fillMaxSize().padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Alarm, null, tint = scheme.primary)
                        Text("  AlarmsBB", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        if (rows != null || editing != null) TextButton({ model.draft.value = null; model.editing.value = null }, enabled = !busy) { Text("Cancelar") }
                    }
                    ringing?.let { current ->
                        Button({ context.startActivity(Intent(context, ClockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) },
                            Modifier.fillMaxWidth()) { Text("Alarma sonando · ${current.label} · Ver controles") }
                    }
                    val draft = rows
                    val editor = editing
                    when {
                        busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        editor != null -> AlarmEditor(editor, alarms.any { it.id == editor.id }, model)
                        draft != null -> Review(draft, days, prefs.lead, model)
                        tab == 2 -> Preferences(prefs, model::configure, { showSetup = true }, { updateRequest++ })
                        else -> key(tab) {
                            Agenda(days, alarms, tab == 1, model, prefs.lead, access, { showSetup = true }) {
                                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmRow(alarm: Alarm, model: ScheduleViewModel, now: LocalDateTime) {
    val expired = alarm.weekdays.isEmpty() && LocalDate.parse(alarm.date).atTime(LocalTime.parse(alarm.time)) <= now
    val snoozed = alarm.snoozes > 0
    val subtitle = when {
        snoozed -> "Pospuesta hasta " + Instant.ofEpochMilli(alarm.trigger).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
        alarm.weekdays.isEmpty() -> LocalDate.parse(alarm.date).label()
        else -> listOf("Lu","Ma","Mi","Ju","Vi","Sá","Do").filterIndexed { i, _ ->
            (i+1).toString() in alarm.weekdays
        }.joinToString(" · ")
    }
    Row(Modifier.fillMaxWidth().clickable(enabled = !alarm.isWork() || !expired) {
        model.editing.value = alarm
    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(alarm.time, style = MaterialTheme.typography.headlineMedium,
                color = if (alarm.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            if (!alarm.isWork()) Text(alarm.label, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(alarm.enabled, { on ->
            if (on && expired) model.editing.value = alarm else model.put(alarm.copy(enabled = on))
        }, enabled = !alarm.isWork() || !expired || snoozed)
    }
}

@Composable
private fun Agenda(
    days: List<Shift>, alarms: List<Alarm>, history: Boolean, model: ScheduleViewModel,
    lead: Int, access: AlarmAccess, openSetup: () -> Unit, pick: () -> Unit
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LifecycleResumeEffect(Unit) {
        now = LocalDateTime.now()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) { while (true) { delay(10000); now = LocalDateTime.now() } }
    val zone = ZoneId.systemDefault()
    val instant = now.atZone(zone).toInstant()
    val next = alarms.filter { access.canSchedule && it.enabled && it.trigger > instant.toEpochMilli() }
        .minByOrNull { it.trigger }?.let { Instant.ofEpochMilli(it.trigger).atZone(zone) }
    val visible = if (history) days.filter { it.date < now.toLocalDate() }.reversed()
        else days.filter { it.date >= now.toLocalDate() }
    val personal = alarms.filterNot { it.isWork() }
    val byId = alarms.associateBy { it.id }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        if (!history) {
            item {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF103835),
                    Color(0xFF006953))), RoundedCornerShape(26.dp)).padding(22.dp)) {
                    Icon(Icons.Default.WbTwilight, null, Modifier.align(Alignment.TopEnd).size(42.dp), Color(0xFFFFD08C))
                    Column(Modifier.padding(end = 42.dp)) {
                        Text("PRÓXIMO DESPERTAR", color = Color(0xFFB4F6DC), fontSize = 12.sp, letterSpacing = 1.sp)
                        Text(next?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: "––:––", color = Color.White,
                            fontSize = 52.sp, lineHeight = 62.sp, fontWeight = FontWeight.Bold)
                        Text(next?.toLocalDate()?.label() ?: "Sin alarmas programadas", color = Color.White)
                        if (next != null) {
                            val minutes = (Duration.between(instant, next.toInstant()).seconds + 59) / 60
                            Text("En ${minutes / 60} h ${minutes % 60} min", color = Color(0xFFB4F6DC))
                        }
                    }
                }
            }
            access.warning?.let { warning ->
                item {
                    OutlinedCard(onClick = openSetup, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(warning, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                            Text("Revisar permisos y batería", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item {
                Button(pick, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Default.AddPhotoAlternate, null)
                    Text("  Importar horario")
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Personales", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({
                        val at = LocalDateTime.now().plusMinutes(5).withSecond(0).withNano(0)
                        model.editing.value = Alarm(date = at.toLocalDate().toString(), time = at.toLocalTime().toString())
                    }) { Text("+ Nueva alarma") }
                }
            }
            items(personal, key = { it.id }) { alarm ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(horizontal = 14.dp)) { AlarmRow(alarm, model, now) }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (history) "Historial" else "Trabajo", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (!history) TextButton({ model.draft.value = listOf(Draft(lead = lead)) }) { Text("+ Agregar turno") }
            }
            if (visible.isEmpty()) Text(if (history) "Aún no hay días anteriores." else
                "Para tablas compartidas, guarda tu nombre en Ajustes e importa la captura con los nombres y las fechas.")
            else if (!history) Text("Toca la hora para personalizar el despertador.", style = MaterialTheme.typography.bodySmall)
        }
        items(visible, key = { it.date.toString() }) { shift ->
            val alarm = byId[Alarm.key(shift.date)]
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(shift.date.label(), fontWeight = FontWeight.Bold)
                            Text(if (shift.start == null) "Descanso" else
                                "Entrada ${shift.start}" + (shift.end?.let { " – $it" } ?: ""))
                        }
                        if (!history) IconButton({
                            model.draft.value = listOf(Draft(date = shift.date, start = shift.start,
                                end = shift.end, rest = shift.start == null, lead = shift.lead, fixedDate = true))
                        }) { Icon(Icons.Default.Edit, "Editar turno") }
                    }
                    if (!history && alarm != null) AlarmRow(alarm, model, now)
                    if (!history && shift.sent) Text("Se envió al Reloj anterior. Verifica duplicados antes de activar.",
                        color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
