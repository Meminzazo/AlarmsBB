package com.meminzazo.alarmsbb.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import java.time.LocalTime

// Start in the middle of many cycles so scrolling through 23/00 or 59/00 is seamless.
private const val cycles = 2001
private fun firstRow(value: Int, count: Int) = cycles / 2 * count + value - 1

internal fun centerRow(first: Int, offset: Int, height: Int) =
    first + 1 + if (height > 0 && offset * 2 >= height) 1 else 0

private fun LazyListState.center() = centerRow(firstVisibleItemIndex, firstVisibleItemScrollOffset,
    layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0)

@Stable
internal class WheelTime(val hours: LazyListState, val minutes: LazyListState) {
    val time by derivedStateOf { LocalTime.of(hours.center() % 24, minutes.center() % 60) }
    val moving get() = hours.isScrollInProgress || minutes.isScrollInProgress
}

@Composable
internal fun rememberWheelTime(initial: LocalTime): WheelTime {
    val hours = rememberLazyListState(firstRow(initial.hour, 24))
    val minutes = rememberLazyListState(firstRow(initial.minute, 60))
    return remember(hours, minutes) { WheelTime(hours, minutes) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(state: LazyListState, count: Int, label: String, height: Dp, font: TextUnit) {
    val center by remember(state) { derivedStateOf { state.center() } }
    val scope = rememberCoroutineScope()
    fun select(index: Int) {
        scope.launch { state.animateScrollToItem((index - 1).coerceIn(0, cycles * count - 3)) }
    }
    val color = MaterialTheme.colorScheme.onBackground
    LazyColumn(
        state = state, flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
        modifier = Modifier.width(118.dp).height(height * 3).clearAndSetSemantics {
            contentDescription = label
            stateDescription = (center % count).toString().padStart(2, '0')
            customActions = listOf(
                CustomAccessibilityAction("Aumentar $label") { select(center + 1); true },
                CustomAccessibilityAction("Disminuir $label") { select(center - 1); true }
            )
        }
    ) {
        items(cycles * count) { index ->
            Box(Modifier.fillMaxWidth().height(height).clickable { select(index) },
                contentAlignment = Alignment.Center) {
                Text((index % count).toString().padStart(2, '0'), fontSize = font,
                    fontWeight = FontWeight.SemiBold, lineHeight = font, maxLines = 1,
                    color = if (index == center) color else color.copy(alpha = 0.23f))
            }
        }
    }
}

@Composable
internal fun TimeWheels(state: WheelTime) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val size = (46f / scale).sp
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Wheel(state.hours, 24, "horas", 72.dp, size)
        Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
            Text(":", fontSize = size, lineHeight = size, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground)
        }
        Wheel(state.minutes, 60, "minutos", 72.dp, size)
    }
}

@Composable
internal fun PickerActions(confirm: String, enabled: Boolean, cancel: () -> Unit, accept: () -> Unit) {
    val textColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    val maxWidth = if (LocalDensity.current.fontScale > 1.2f) 340.dp else 248.dp
    Surface(Modifier.padding(vertical = 8.dp).widthIn(max = maxWidth).fillMaxWidth(),
        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(cancel, Modifier.weight(1f), colors = textColors) { Text("Cancelar", fontWeight = FontWeight.Bold) }
            VerticalDivider(Modifier.height(18.dp))
            TextButton(accept, Modifier.weight(1f), enabled = enabled, colors = textColors) {
                Text(confirm, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickerSheet(cancel: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = cancel, sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = null, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun PickTime(title: String, time: LocalTime?, change: (LocalTime) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(time?.toString() ?: "Elegir", style = MaterialTheme.typography.titleLarge)
        }
    }
    if (open) PickerSheet({ open = false }) {
        val picker = rememberWheelTime(time ?: LocalTime.of(7, 0))
        Text(title, style = MaterialTheme.typography.titleMedium)
        TimeWheels(picker)
        PickerActions("Listo", !picker.moving, { open = false }) {
            change(picker.time)
            open = false
        }
    }
}
