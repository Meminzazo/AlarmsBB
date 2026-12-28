package com.meminzazo.alarmsbb.presentation

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.meminzazo.alarmsbb.domain.model.*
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

private val vibrations = listOf("Desactivada", "Larga", "Doble")

@Composable
fun DefaultsEditor(profile: AlarmProfile, model: ScheduleViewModel) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Se aplican a las alarmas nuevas y existentes que usen estos ajustes. Las personalizadas conservan sus cambios.")
        HorizontalDivider()
        ProfileControls(profile, model) { model.editingDefaults.value = it }
        Button({ model.saveDefaults(profile) }, Modifier.fillMaxWidth()) { Text("Guardar ajustes generales") }
        TextButton({ model.editingDefaults.value = AlarmProfile() }) { Text("Restablecer valores originales") }
    }
}

@Composable
fun AlarmPreferences(alarm: Alarm, defaults: AlarmProfile, model: ScheduleViewModel, update: (Alarm) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Personalizar esta alarma", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Switch(!alarm.useDefaults, { update(alarm.copy(useDefaults = !it)) })
    }
    if (alarm.useDefaults) {
        val sound = if (defaults.tone.isBlank()) "Tono del sistema" else "Tono personalizado"
        val volume = if (defaults.gradual) "Gradual hasta ${defaults.volume}%" else "${defaults.volume}%"
        val snooze = when (defaults.limit) {
            0 -> "Sin posponer"
            1 -> "Posponer una vez · ${defaults.interval} min"
            else -> "Posponer ${defaults.limit} veces · ${defaults.interval} min"
        }
        val background = if (defaults.background.isBlank()) "Fondo original" else "Fondo personalizado"
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Usa los ajustes generales", style = MaterialTheme.typography.titleSmall)
                Text("$sound · $volume")
                Text("Vibración · ${vibrations[defaults.vibration]}")
                Text(snooze)
                Text(background)
            }
        }
    } else {
        Text("Los cambios en los ajustes generales no afectarán a esta alarma.",
            style = MaterialTheme.typography.bodySmall)
        ProfileControls(alarm.profile, model) { update(alarm.copy(profile = it)) }
    }
}

@Composable
private fun ProfileControls(profile: AlarmProfile, model: ScheduleViewModel, update: (AlarmProfile) -> Unit) {
    val context = LocalContext.current
    fun persist(uri: Uri?, background: Boolean) {
        if (uri == null) return
        if (uri.scheme != "content" || runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isFailure) {
            model.message.value = "Elige un archivo que se pueda conservar en este dispositivo."
            return
        }
        update(if (background) profile.copy(background = uri.toString()) else profile.copy(tone = uri.toString()))
    }
    val file = rememberLauncherForActivityResult(OpenDocument()) { persist(it, false) }
    val photo = rememberLauncherForActivityResult(OpenDocument()) { persist(it, true) }
    val ringtone = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.let {
            val uri = IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            if (uri?.scheme == "content") update(profile.copy(tone = uri.toString()))
        }
    }
    val title by produceState("Tono predeterminado", profile.tone) {
        value = if (profile.tone.isBlank()) "Tono predeterminado" else withContext(Dispatchers.IO) {
            runCatching { RingtoneManager.getRingtone(context, profile.tone.toUri())?.getTitle(context) }
                .getOrNull() ?: "Audio personalizado"
        }
    }
    Text("Sonido", fontWeight = FontWeight.Bold)
    Text(title)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton({
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, profile.tone.takeIf { it.isNotBlank() }?.let(Uri::parse)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            runCatching { ringtone.launch(intent) }.onFailure { model.message.value = "Elige un archivo de audio." }
        }) { Text("Tonos") }
        TextButton({ file.launch(arrayOf("audio/*")) }) { Text("Archivo") }
        TextButton({ update(profile.copy(tone = "")) }) { Text("Restablecer") }
    }
    Text("Volumen · ${profile.volume}% del volumen de alarmas del sistema")
    Slider(profile.volume.toFloat(), { update(profile.copy(volume = it.toInt())) }, valueRange = 5f..100f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Subir gradualmente", Modifier.weight(1f))
        Switch(profile.gradual, { update(profile.copy(gradual = it)) })
    }
    Choice("Vibración", vibrations, profile.vibration) {
        update(profile.copy(vibration = it))
    }
    HorizontalDivider()
    Text("Posponer alarma", fontWeight = FontWeight.Bold)
    val intervals = listOf(5, 10, 15)
    Choice("Intervalo", intervals.map { "$it min" }, intervals.indexOf(profile.interval)) {
        update(profile.copy(interval = intervals[it]))
    }
    Choice("Repeticiones", listOf("Ninguna","1","2","3","4","5"), profile.limit) {
        update(profile.copy(limit = it))
    }
    HorizontalDivider()
    Text("Fondo al sonar", fontWeight = FontWeight.Bold)
    Row {
        TextButton({ photo.launch(arrayOf("image/*")) }) {
            Text(if (profile.background.isEmpty()) "Elegir fondo" else "Cambiar fondo")
        }
        if (profile.background.isNotEmpty()) TextButton({ update(profile.copy(background = "")) }) {
            Text("Quitar fondo")
        }
    }
}
