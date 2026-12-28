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
import android.app.Activity
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Choice(label: String, values: List<String>, index: Int, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            TextButton({ open = true }) { Text(values[index] + " ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                values.forEachIndexed { i, value ->
                    DropdownMenuItem(text = { Text(value) }, onClick = { change(i); open = false })
                }
            }
        }
    }
}

@Composable
fun AlarmEditor(alarm: Alarm, existing: Boolean, model: ScheduleViewModel) {
    val context = LocalContext.current
    fun update(value: Alarm) { model.editing.value = value }
    fun persist(uri: Uri?, background: Boolean) {
        if (uri == null) return
        if (uri.scheme != "content" || runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isFailure) {
            model.message.value = "Elige un archivo que se pueda conservar en este dispositivo."
            return
        }
        update(if (background) alarm.copy(background = uri.toString()) else alarm.copy(tone = uri.toString()))
    }
    val file = rememberLauncherForActivityResult(OpenDocument()) { persist(it, false) }
    val photo = rememberLauncherForActivityResult(OpenDocument()) { persist(it, true) }
    val ringtone = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.let {
            val uri = IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            if (uri?.scheme == "content") update(alarm.copy(tone = uri.toString()))
        }
    }
    val title by produceState("Tono predeterminado", alarm.tone) {
        value = if (alarm.tone.isBlank()) "Tono predeterminado" else withContext(Dispatchers.IO) {
            runCatching { RingtoneManager.getRingtone(context, alarm.tone.toUri())?.getTitle(context) }
                .getOrNull() ?: "Audio personalizado"
        }
    }
    val work = alarm.isWork()
    val date = LocalDate.parse(alarm.date)
    val time = LocalTime.parse(alarm.time)
    val repeat = alarm.weekdays.isNotEmpty()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (work) alarm.label else if (existing) "Editar alarma" else "Nueva alarma",
            style = MaterialTheme.typography.headlineSmall)
        if (!work) {
            OutlinedTextField(alarm.label, { update(alarm.copy(label = it.take(64))) },
                Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
            var pickedDate by remember { mutableStateOf(existing) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PickTime("Hora", time) {
                    val today = LocalDate.now()
                    val nextDate = when {
                        pickedDate -> date
                        today.atTime(it) <= LocalDateTime.now() -> today.plusDays(1)
                        else -> today
                    }
                    update(alarm.copy(time = it.toString(), date = nextDate.toString()))
                }
                if (!repeat) TextButton({
                    DatePickerDialog(context, { _, y, m, d ->
                        pickedDate = true
                        update(alarm.copy(date = LocalDate.of(y,m+1,d).toString()))
                    }, date.year, date.monthValue-1, date.dayOfMonth).show()
                }) { Text(date.label()) }
            }
            Text(if (repeat) "Repetir cada semana" else "Una sola vez · Elige días para repetir")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Lu","Ma","Mi","Ju","Vi","Sá","Do").forEachIndexed { i, name ->
                    val day = (i+1).toString()
                    val selected = day in alarm.weekdays
                    FilterChip(selected, {
                        val days = if (selected) alarm.weekdays.replace(day, "") else alarm.weekdays + day
                        update(alarm.copy(weekdays = days))
                    }, { Text(name) })
                }
            }
        } else Text("${date.label()} · $time\nEdita el turno para cambiar la hora de despertar.")
        HorizontalDivider()
        Text("Sonido", fontWeight = FontWeight.Bold)
        Text(title)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, alarm.tone.takeIf { it.isNotBlank() }?.let(Uri::parse)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                runCatching { ringtone.launch(intent) }.onFailure { model.message.value = "Elige un archivo de audio." }
            }) { Text("Tonos") }
            TextButton({ file.launch(arrayOf("audio/*")) }) { Text("Archivo") }
            TextButton({ update(alarm.copy(tone = "")) }) { Text("Restablecer") }
        }
        Text("Volumen · ${alarm.volume}% del volumen de alarmas del sistema")
        Slider(alarm.volume.toFloat(), { update(alarm.copy(volume = it.toInt())) }, valueRange = 5f..100f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Subir gradualmente", Modifier.weight(1f))
            Switch(alarm.gradual, { update(alarm.copy(gradual = it)) })
        }
        Choice("Vibración", listOf("Desactivada", "Larga", "Doble"), alarm.vibration) {
            update(alarm.copy(vibration = it))
        }
        HorizontalDivider()
        val intervals = listOf(5,10,15)
        Choice("Posponer", intervals.map { "$it min" }, intervals.indexOf(alarm.interval)) {
            update(alarm.copy(interval = intervals[it]))
        }
        Choice("Repeticiones", listOf("Ninguna","1","2","3","4","5"), alarm.limit) {
            update(alarm.copy(limit = it))
        }
        Row {
            TextButton({ photo.launch(arrayOf("image/*")) }) {
                Text(if (alarm.background.isEmpty()) "Elegir fondo" else "Cambiar fondo")
            }
            if (alarm.background.isNotEmpty()) TextButton({ update(alarm.copy(background = "")) }) {
                Text("Quitar fondo")
            }
        }
        val future = repeat || date.atTime(time) > LocalDateTime.now()
        if (!future) Text("Elige una fecha y hora futuras.", color = MaterialTheme.colorScheme.error)
        Button({ model.put(alarm.copy(label = alarm.label.trim().ifBlank { "Alarma" }, enabled = true)) },
            Modifier.fillMaxWidth(), enabled = future) { Text("Guardar y activar") }
        if (!work && existing) {
            var confirm by remember { mutableStateOf(false) }
            TextButton({ confirm = true }) { Text("Eliminar alarma", color = MaterialTheme.colorScheme.error) }
            if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("¿Eliminar esta alarma?") },
                confirmButton = { TextButton({ model.delete(alarm.id) }) { Text("Eliminar") } },
                dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
        }
    }
}
