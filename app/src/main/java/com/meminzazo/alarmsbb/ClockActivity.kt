package com.meminzazo.alarmsbb

import android.graphics.ImageDecoder
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.core.net.toUri
import android.os.Bundle
import android.view.KeyEvent
import com.meminzazo.alarmsbb.alarm.handleAlarmKey
import android.view.WindowManager
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meminzazo.alarmsbb.alarm.RingService
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.presentation.label
import kotlinx.coroutines.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class ClockActivity : ComponentActivity() {
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleAlarmKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        handleAlarmKey(event) || super.onKeyUp(keyCode, event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val alarm by RingService.ringing.collectAsStateWithLifecycle()
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFD1DCFF))) {
                val current = alarm
                if (current == null) LaunchedEffect(Unit) { finish() }
                else key(current.id, current.trigger) { RingScreen(current) }
            }
        }
    }

    @Composable
    private fun RingScreen(alarm: Alarm) {
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) {
            while (true) { delay(1000); now = LocalDateTime.now() }
        }
        val image by produceState<ImageBitmap?>(null, alarm.profile.background) {
            if (alarm.profile.background.isNotEmpty()) value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(contentResolver, alarm.profile.background.toUri())
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 1280).coerceAtLeast(1))
                    }.asImageBitmap()
                }.getOrNull()
            }
        }
        fun control(action: String) { startService(RingService.control(this, alarm, action)) }

        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF294FA6), Color(0xFF10182F), Color(0xFF090D1D))))) {
            image?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                Text(alarm.label, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center)
                Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.White,
                    fontSize = 76.sp, lineHeight = 86.sp)
                Text(now.toLocalDate().label(), color = Color.White)
                val shortcuts = if (alarm.snoozes < alarm.profile.limit)
                    "Vol+ para posponer · Vol− para apagar" else "Vol− para apagar"
                DismissTarget { control(RingService.DISMISS) }
                Text("Desliza el círculo para apagar", color = Color.White, textAlign = TextAlign.Center)
                if (alarm.snoozes < alarm.profile.limit) {
                    Button({ control(RingService.SNOOZE) }, Modifier.heightIn(min = 56.dp)) {
                        Text("Posponer ${alarm.profile.interval} min · ${alarm.profile.limit - alarm.snoozes} restantes")
                    }
                }
                Text(shortcuts, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun DismissTarget(dismiss: () -> Unit) {
    val onDismiss by rememberUpdatedState(dismiss)
    var drag by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.size(160.dp).background(Color.White.copy(alpha = 0.10f), CircleShape),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(122.dp).background(Color.White.copy(alpha = 0.12f), CircleShape))
        Box(Modifier.offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }
            .size(84.dp).background(Color.White, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "Apagar alarma"
                onClick { onDismiss(); true }
            }
            .pointerInput(Unit) {
                val threshold = 46.dp.toPx()
                detectDragGestures(
                    onDragCancel = { drag = Offset.Zero },
                    onDragEnd = {
                        if (drag.getDistance() >= threshold) onDismiss()
                        drag = Offset.Zero
                    }
                ) { change, amount ->
                    change.consume()
                    val next = drag + amount
                    drag = next / maxOf(1f, next.getDistance() / (threshold * 1.6f))
                }
            }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, null, Modifier.size(42.dp), tint = Color(0xFF27468D))
        }
    }
}
