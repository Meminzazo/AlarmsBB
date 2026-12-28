package com.meminzazo.alarmsbb.presentation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meminzazo.alarmsbb.domain.model.Alarm
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-MX")
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", spanish)
internal val week = listOf(DayOfWeek.SUNDAY) + DayOfWeek.values().take(6)

internal fun monthGrid(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1)
    val sunday = first.minusDays((first.dayOfWeek.value % 7).toLong())
    return List(42) { sunday.plusDays(it.toLong()) }
}

internal fun Alarm.onDate(day: LocalDate) = copy(date = day.toString(), weekdays = "")

internal fun Alarm.atTime(selected: LocalTime, fixed: Boolean, now: LocalDateTime): Alarm {
    val today = now.toLocalDate()
    val next = when {
        fixed -> LocalDate.parse(date)
        today.atTime(selected) > now -> today
        else -> today.plusDays(1)
    }
    return copy(time = selected.toString(), date = next.toString())
}

@Composable
internal fun RepeatDays(days: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        week.forEach { day ->
            // Keep ISO weekday numbers even though the calendar starts on Sunday.
            val number = day.value.toString()
            val checked = number in days
            val name = day.getDisplayName(TextStyle.FULL, spanish)
            Box(Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = name }
                .toggleable(checked, role = Role.Checkbox) {
                    onChange(if (it) days + number else days.replace(number, ""))
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).background(if (checked) colors.primary else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(if (day == DayOfWeek.WEDNESDAY) "X" else name.take(1).uppercase(spanish),
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        color = if (checked) colors.onPrimary else colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun DateButton(initial: LocalDate?, label: String, modifier: Modifier = Modifier,
    repeating: Boolean = false, change: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(modifier.clickable(onClickLabel = "Elegir fecha") { open = true }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Icon(Icons.Default.CalendarToday, "Calendario", Modifier.size(21.dp))
    }
    if (open) PickerSheet({ open = false }) {
        val today = LocalDate.now()
        var selectedEpoch by rememberSaveable { mutableLongStateOf(maxOf(initial ?: today, today).toEpochDay()) }
        val selected = LocalDate.ofEpochDay(selectedEpoch)
        var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(selected).toString()) }
        val month = YearMonth.parse(monthKey)
        val earliest = YearMonth.from(today)
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ monthKey = month.minusMonths(1).toString() }, enabled = month > earliest) {
                Icon(Icons.Default.ChevronLeft, "Mes anterior")
            }
            Box {
                var years by remember { mutableStateOf(false) }
                TextButton({ years = true }) {
                    Text(month.format(monthFormat).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Icon(Icons.Default.ArrowDropDown, "Elegir año")
                }
                DropdownMenu(expanded = years, onDismissRequest = { years = false }) {
                    for (year in today.year..maxOf(today.year + 10, month.year)) {
                        DropdownMenuItem(text = { Text(year.toString()) }, onClick = {
                            monthKey = maxOf(earliest, month.withYear(year)).toString()
                            years = false
                        })
                    }
                }
            }
            IconButton({ monthKey = month.plusMonths(1).toString() }) {
                Icon(Icons.Default.ChevronRight, "Mes siguiente")
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            week.forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(day.getDisplayName(TextStyle.SHORT, spanish).take(3).uppercase(spanish),
                        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
        }
        remember(month) { monthGrid(month).chunked(7) }.forEach { dates ->
            Row(Modifier.fillMaxWidth()) {
                dates.forEach { day ->
                    val allowed = day >= today && YearMonth.from(day) == month
                    val chosen = day == selected && allowed
                    val ink = when {
                        chosen -> colors.onPrimary
                        !allowed -> colors.onSurface.copy(alpha = 0.23f)
                        day == today -> colors.primary
                        else -> colors.onSurface
                    }
                    Box(Modifier.weight(1f).heightIn(min = 42.dp).semantics {
                        contentDescription = day.label()
                        this.selected = chosen
                    }.clickable(enabled = allowed) { selectedEpoch = day.toEpochDay() },
                        contentAlignment = Alignment.Center) {
                        val outline = if (day == today) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier
                        Box(Modifier.size(32.dp).then(outline)
                            .background(if (chosen) colors.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium, color = ink)
                        }
                    }
                }
            }
        }
        if (repeating) Text("Al elegir una fecha, la alarma sonará una sola vez.",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        PickerActions("Listo", selected >= today && YearMonth.from(selected) == month, { open = false }) {
            change(selected)
            open = false
        }
    }
}
