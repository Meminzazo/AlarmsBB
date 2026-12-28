package com.meminzazo.alarmsbb.presentation

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.meminzazo.alarmsbb.domain.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

fun LocalDate.label(): String = format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.forLanguageTag("es-MX")))

internal fun leadLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        minutes == 0 -> "Al entrar"
        hours == 0 -> "$rest min antes"
        rest == 0 -> "$hours h antes"
        else -> "$hours h $rest min antes"
    }
}

@Composable
private fun LeadPicker(minutes: Int?, change: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { menu = true }) {
            Text(minutes?.let(::leadLabel) ?: "Varios tiempos")
            Icon(Icons.Default.ArrowDropDown, contentDescription = "Elegir anticipación")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            listOf(0, 30, 60, 90, 120, 150, 180).forEach { value ->
                DropdownMenuItem(
                    text = { Text(leadLabel(value)) },
                    trailingIcon = { if (minutes == value) Icon(Icons.Default.Check, "Seleccionado") },
                    onClick = { menu = false; change(value) }
                )
            }
            DropdownMenuItem(text = { Text("Personalizar…") }, onClick = {
                menu = false
                custom = true
            })
        }
    }
    if (custom) {
        val initial = minutes ?: Settings().lead
        var hours by remember { mutableStateOf((initial / 60).toString()) }
        var mins by remember { mutableStateOf((initial % 60).toString()) }
        val h = hours.toIntOrNull()?.takeIf { it in 0..23 }
        val m = mins.toIntOrNull()?.takeIf { it in 0..59 }
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text("Tiempo antes de entrar") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DurationField("Horas", hours, "0–23", h == null) { hours = it }
                    DurationField("Minutos", mins, "0–59", m == null) { mins = it }
                }
            },
            confirmButton = {
                TextButton(enabled = h != null && m != null, onClick = {
                    if (h != null && m != null) {
                        custom = false
                        change(h * 60 + m)
                    }
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton({ custom = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun RowScope.DurationField(
    title: String, value: String, range: String, invalid: Boolean, change: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) change(it) },
        modifier = Modifier.weight(1f),
        label = { Text(title) },
        supportingText = { Text(range) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        isError = invalid
    )
}

@Composable
fun Review(rows: List<Draft>, saved: List<Shift>, lead: Int, model: ScheduleViewModel) {
    val shifts = rows.mapNotNull { it.shift() }
    val duplicate = shifts.distinctBy { it.date }.size != shifts.size
    val conflict = shifts.any { shift ->
        val origin = shift.movedFrom
        origin != null && (saved.any { it.date == shift.date && it.start != null } ||
            shifts.any { it.date == origin })
    }
    val changed = saved.filter { old -> old.sent && shifts.any { it.date == old.date } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Comprueba las fechas y horas. Los avisos pasados se omiten al guardar.")
            val working = rows.filterNot { it.rest }
            if (working.size > 1) {
                Spacer(Modifier.height(12.dp))
                Text("Anticipación para todos los turnos", fontWeight = FontWeight.Bold)
                LeadPicker(working.map { it.lead }.distinct().singleOrNull()) { minutes ->
                    model.draft.value = rows.map { if (it.rest) it else it.copy(lead = minutes) }
                }
            }
        }
        itemsIndexed(rows) { index, row ->
            fun update(value: Draft) { model.draft.value = rows.toMutableList().apply { set(index, value) } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    if (row.source.isNotBlank()) Text(row.source, style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DateButton(row.date, row.date?.label() ?: "Elegir fecha", Modifier.weight(1f)) {
                            update(row.copy(date = it))
                        }
                        IconButton(onClick = { model.draft.value = rows.filterIndexed { i, _ -> i != index } }) {
                            Icon(Icons.Default.Close, "Quitar fila")
                        }
                    }
                    if (row.originalDate != null && row.originalDate != row.date) {
                        Text("Se moverá el turno del ${row.originalDate.label()}.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(row.rest, { update(row.copy(rest = it)) })
                        Text("Descanso")
                    }
                    if (!row.rest) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            PickTime("Entrada", row.start) { update(row.copy(start = it)) }
                            PickTime("Salida", row.end) { update(row.copy(end = it)) }
                        }
                        LeadPicker(row.lead) { update(row.copy(lead = it)) }
                    }
                    val shift = row.shift()
                    if (shift == null) Text("Falta fecha o entrada", color = MaterialTheme.colorScheme.error)
                    shift?.alarm?.let {
                        Text("Despertar · ${it.toLocalTime()} · ${it.toLocalDate().label()}", fontWeight = FontWeight.Bold)
                        if (it <= LocalDateTime.now()) Text("La hora de despertar ya pasó. Se omitirá este turno.")
                    }
                }
            }
        }
        item {
            OutlinedButton({ model.draft.value = rows + Draft(lead = lead) }) { Text("Agregar día") }
            if (conflict) Text("Ya existe un turno en esa fecha. Elige un día libre.",
                color = MaterialTheme.colorScheme.error)
            if (duplicate) Text("Hay fechas repetidas. Deja una entrada por día.", color = MaterialTheme.colorScheme.error)
            changed.forEach {
                Text("Ya enviaste ${it.alarm?.toLocalTime()} del ${it.alarm?.toLocalDate()?.label()}. Revisa si sigue activa en el Reloj anterior.", color = MaterialTheme.colorScheme.error)
            }
            Button({ model.save(shifts) }, Modifier.fillMaxWidth(),
                enabled = !conflict && !duplicate && shifts.isNotEmpty() && shifts.size == rows.size) { Text("Confirmar horario") }
            TextButton({ model.draft.value = null }) { Text("Cancelar") }
        }
    }
}

@Composable
fun Preferences(options: Settings, change: (Settings) -> Unit, openSetup: () -> Unit,
                checkUpdate: () -> Unit, openDefaults: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(openDefaults, Modifier.fillMaxWidth()) { Text("Ajustes generales de alarmas") }
        Text("Tono, volumen, vibración, repeticiones y fondo para las alarmas personales y de trabajo.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton(openSetup, Modifier.fillMaxWidth()) { Text("Permisos y batería") }
        var name by rememberSaveable(options.personName) { mutableStateOf(options.personName) }
        OutlinedTextField(name, { name = it.take(96) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Nombre en el horario") },
            supportingText = { Text("Solo para tablas compartidas. Se guarda en este dispositivo.") })
        if (name.trim() != options.personName) {
            TextButton({ change(options.copy(personName = name.trim())) },
                enabled = name.isBlank() || name.any(Char::isLetter)) {
                Text(if (name.isBlank()) "Quitar nombre" else "Guardar nombre")
            }
        }
        HorizontalDivider()
        Text("Anticipación para nuevos turnos", fontWeight = FontWeight.Bold)
        Text("Puedes ajustar cada día al revisar el horario. Los turnos ya guardados conservan su anticipación.")
        LeadPicker(options.lead) { change(options.copy(lead = it)) }
        HorizontalDivider()
        Text("Importación semanal", fontWeight = FontWeight.Bold)
        PickTime("Hora del recordatorio", LocalTime.parse(options.notice)) { change(options.copy(notice = it.toString())) }
        Text("Este aviso solo te recuerda importar la imagen. Las alarmas suenan en AlarmsBB.")
        Text("Recordarme importar el horario", fontWeight = FontWeight.Bold)
        listOf(5 to "Viernes", 6 to "Sábado", 0 to "Desactivado").forEach { (value, label) ->
            Row(Modifier.fillMaxWidth().clickable { change(options.copy(weekly = value)) },
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(options.weekly == value, { change(options.copy(weekly = value)) })
                Text(label)
            }
        }
        UpdateSection(checkUpdate)
    }
}
