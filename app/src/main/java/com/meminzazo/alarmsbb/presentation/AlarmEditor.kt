package com.meminzazo.alarmsbb.presentation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meminzazo.alarmsbb.domain.model.*
import java.time.*

@Composable
fun AlarmEditor(
    alarm: Alarm, original: Alarm?, model: ScheduleViewModel, defaults: AlarmProfile, shift: Shift?
) {
    fun update(value: Alarm) { model.editing.value = value }
    val existing = original != null
    val work = alarm.isWork()
    val repeat = alarm.weekdays.isNotEmpty()
    var pickedDate by rememberSaveable(alarm.id) { mutableStateOf(existing) }
    var confirm by rememberSaveable(alarm.id) { mutableStateOf(false) }
    val wheels = rememberWheelTime(LocalTime.parse(alarm.time))
    val time = wheels.time
    val now = LocalDateTime.now()
    val adjusted = if (work) shift?.withWakeTime(time) else null
    val scheduled = if (work) {
        val wake = adjusted?.alarm
        if (wake == null) alarm else alarm.copy(date = wake.toLocalDate().toString(), time = time.toString())
    } else alarm.atTime(time, pickedDate, now)
    val date = LocalDate.parse(scheduled.date)
    val edited = scheduled.copy(label = alarm.label.trim().ifBlank { "Alarma" })
    val preferencesOnly = edited.sameSchedule(original)
    val future = repeat || date.atTime(time) > now
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeWheels(wheels)
            Surface(shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (work) {
                        Text("Despertar · ${date.label()}", fontWeight = FontWeight.SemiBold)
                        if (adjusted != null) {
                            Text("Entrada · ${adjusted.date.label()} · ${adjusted.start}")
                            Text(leadLabel(adjusted.lead), color = colors.primary)
                        }
                        Text("Para mover el turno, usa el lápiz en Trabajo.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        val label = when {
                            alarm.weekdays.length == 7 -> "Todos los días"
                            repeat -> "Cada semana"
                            date == now.toLocalDate() -> "Hoy · ${date.label()}"
                            date == now.toLocalDate().plusDays(1) -> "Mañana · ${date.label()}"
                            else -> date.label()
                        }
                        DateButton(date, label, Modifier.fillMaxWidth(), repeating = repeat) { selected ->
                            pickedDate = true
                            update(alarm.onDate(selected))
                        }
                        RepeatDays(alarm.weekdays) { days ->
                            val next = if (days.isEmpty() && date.atTime(time) <= LocalDateTime.now())
                                LocalDate.now().plusDays(1) else date
                            update(alarm.copy(weekdays = days, date = next.toString()))
                        }
                        TextField(alarm.label, { update(alarm.copy(label = it.take(64))) },
                            Modifier.fillMaxWidth(), placeholder = { Text("Nombre de la alarma") }, singleLine = true,
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent))
                    }
                    if (work) HorizontalDivider(color = colors.outlineVariant)
                    AlarmPreferences(alarm, defaults, model, ::update)
                }
            }
            if (!work && existing) TextButton({ confirm = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.Default.Delete, null, tint = colors.error)
                Text("Eliminar alarma", color = colors.error)
            }
            Spacer(Modifier.height(4.dp))
        }
        if (preferencesOnly && original?.enabled == false) Text("La alarma seguirá desactivada.")
        else if (preferencesOnly && alarm.snoozes > 0) Text("Se mantendrá la hora pospuesta.")
        else if (!future && !preferencesOnly) Text("Elige una fecha y hora futuras.", color = colors.error)
        PickerActions("Guardar", !wheels.moving && (preferencesOnly || future) &&
            (!work || (existing && adjusted != null)), { model.editing.value = null }) {
            when {
                preferencesOnly -> model.updatePreferences(edited)
                work && shift != null -> model.changeWake(shift, edited)
                else -> model.put(edited.copy(enabled = true))
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("¿Eliminar esta alarma?") },
        confirmButton = { TextButton({ model.delete(alarm.id) }) { Text("Eliminar") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}
