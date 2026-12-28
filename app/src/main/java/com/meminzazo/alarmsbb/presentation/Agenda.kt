package com.meminzazo.alarmsbb.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.meminzazo.alarmsbb.domain.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val alarmShape = RoundedCornerShape(24.dp)

private fun LocalDate.relativeTo(today: LocalDate) = when (this) {
    today -> "Hoy"
    today.plusDays(1) -> "Mañana"
    else -> label()
}

@Composable
private fun NextAlarm(next: Alarm?, now: ZonedDateTime, allowed: Boolean) {
    val at = next?.let { Instant.ofEpochMilli(it.trigger).atZone(now.zone) }
    val title = when {
        !allowed -> "Revisa los permisos"
        at == null -> "Sin alarmas activas"
        else -> {
            val mins = (Duration.between(now, at).seconds + 59) / 60
            when {
                Duration.between(now, at).seconds < 60 -> "Alarma en menos de un minuto"
                mins < 60 -> "Alarma en $mins\u00A0min"
                mins % 60 == 0L -> "Alarma en ${mins / 60}\u00A0h"
                else -> "Alarma en ${mins / 60}\u00A0h ${mins % 60}\u00A0min"
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center)
        if (at != null && allowed) {
            Spacer(Modifier.height(8.dp))
            Text("${at.toLocalDate().relativeTo(now.toLocalDate())} · ${at.format(clockFormat)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun AlarmRow(alarm: Alarm, model: ScheduleViewModel, now: ZonedDateTime, shift: Shift? = null, editShift: (() -> Unit)? = null) {
    val snoozed = alarm.snoozes > 0
    val active = alarm.enabled
    val date = LocalDate.parse(alarm.date)
    val expired = !snoozed && alarm.weekdays.isEmpty() &&
        date.atTime(LocalTime.parse(alarm.time)) <= now.toLocalDateTime()
    val whenLabel = when {
        snoozed -> "Pospuesta hasta " + Instant.ofEpochMilli(alarm.trigger).atZone(now.zone).format(clockFormat)
        alarm.weekdays.isNotEmpty() -> listOf("Lu","Ma","Mi","Ju","Vi","Sá","Do")
            .filterIndexed { i, _ -> (i + 1).toString() in alarm.weekdays }.joinToString("  ")
        expired && !alarm.isWork() -> "Toca para volver a usar"
        else -> date.relativeTo(now.toLocalDate())
    }
    val colors = MaterialTheme.colorScheme
    Surface(shape = alarmShape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.clickable { model.edit(alarm) }.padding(start = 22.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val label = if (shift == null) alarm.label else {
                    val hours = "${shift.start}" + (shift.end?.let { " – $it" } ?: "")
                    if (shift.date == date) "Turno · $hours" else "${shift.date.label()} · $hours"
                }
                Text(label, style = MaterialTheme.typography.bodyMedium,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
                Text(alarm.time, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Normal,
                    color = if (active) colors.onSurface else colors.outline)
                Text(whenLabel + if (alarm.useDefaults) "" else " · Personalizada",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (editShift != null) IconButton(editShift) { Icon(Icons.Default.Edit, "Editar turno") }
            Switch(active, { on ->
                if (on && expired) model.edit(alarm) else model.put(alarm.copy(enabled = on))
            }, enabled = !alarm.isWork() || !expired, modifier = Modifier.semantics {
                contentDescription = "${alarm.label}, ${alarm.time}"
            })
        }
    }
}

@Composable
fun Agenda(
    days: List<Shift>, alarms: List<Alarm>, model: ScheduleViewModel, lead: Int,
    access: AlarmAccess, listState: LazyListState, openSetup: () -> Unit, openSettings: () -> Unit, pick: () -> Unit
) {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LifecycleResumeEffect(Unit) {
        now = ZonedDateTime.now()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10000)
            val current = ZonedDateTime.now()
            if (current.toLocalDate() != now.toLocalDate()) model.restore()
            now = current
        }
    }
    val next = alarms.filter { it.enabled && it.trigger > now.toInstant().toEpochMilli() }.minByOrNull { it.trigger }
    val personal = alarms.filterNot { it.isWork() }
    val byId = alarms.associateBy { it.id }
    val shifts = days.filter { it.date >= now.toLocalDate() || (byId[Alarm.key(it.date)]?.snoozes ?: 0) > 0 }
    LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            NextAlarm(next, now, access.canSchedule)
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Alarmas", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                IconButton({
                    val at = LocalDateTime.now().plusMinutes(5).withSecond(0).withNano(0)
                    model.edit(Alarm(label = "", date = at.toLocalDate().toString(), time = at.toLocalTime().toString()))
                }) { Icon(Icons.Default.Add, "Nueva alarma personal", Modifier.size(30.dp)) }
                IconButton(openSettings) { Icon(Icons.Default.Settings, "Ajustes") }
            }
        }
        access.warning?.let { warning ->
            item {
                Surface(onClick = openSetup, shape = alarmShape, color = MaterialTheme.colorScheme.errorContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text(warning)
                        Text("Revisar permisos y batería", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (personal.isEmpty()) item {
            Text("Pulsa + para crear una alarma personal.", Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(personal, key = { it.id }) { AlarmRow(it, model, now) }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Trabajo", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                IconButton({ model.draft.value = listOf(Draft(lead = lead)) }) {
                    Icon(Icons.Default.Add, "Agregar turno", Modifier.size(28.dp))
                }
            }
            FilledTonalButton(pick, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Default.AddPhotoAlternate, null)
                Spacer(Modifier.width(10.dp))
                Text("Importar horario")
            }
            if (shifts.isEmpty()) Text("Para una tabla compartida, guarda tu nombre en Ajustes.",
                Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
        }
        items(shifts, key = { Alarm.key(it.date) }) { shift ->
            val alarm = byId[Alarm.key(shift.date)]
            val edit = {
                model.draft.value = listOf(Draft(date = shift.date, start = shift.start, end = shift.end,
                    rest = shift.start == null, lead = shift.lead, originalDate = shift.date))
            }
            if (alarm != null) {
                AlarmRow(alarm, model, now, shift, edit)
                if (shift.sent) Text("Enviada al Reloj anterior. Comprueba que no esté duplicada.")
            } else {
                Surface(onClick = edit, shape = alarmShape) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(shift.date.relativeTo(now.toLocalDate()), Modifier.weight(1f))
                        Text(if (shift.start == null) "Descanso" else "Entrada ${shift.start}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
