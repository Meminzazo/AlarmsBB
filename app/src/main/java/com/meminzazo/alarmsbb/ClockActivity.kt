package com.meminzazo.alarmsbb

import android.graphics.ImageDecoder
import androidx.core.net.toUri
import android.os.Bundle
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val alarm by RingService.ringing.collectAsStateWithLifecycle()
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF99EAD4))) {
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
        val image by produceState<ImageBitmap?>(null, alarm.background) {
            if (alarm.background.isNotEmpty()) value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(contentResolver, alarm.background.toUri())
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 1280).coerceAtLeast(1))
                    }.asImageBitmap()
                }.getOrNull()
            }
        }
        fun control(action: String) { startService(RingService.control(this, alarm, action)) }

        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF135B58), Color(0xFF10172C))))) {
            image?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                Text("ALARMSBB", color = Color.White, letterSpacing = 4.sp)
                Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.White,
                    fontSize = 76.sp, lineHeight = 86.sp)
                Text(now.toLocalDate().label(), color = Color.White)
                Text(alarm.label, color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(32.dp))
                var slide by remember { mutableFloatStateOf(0f) }
                Text("Desliza para apagar →", color = Color.White)
                Slider(slide, { slide = it }, Modifier.widthIn(max = 320.dp), onValueChangeFinished = {
                    if (slide >= 0.85f) control(RingService.DISMISS)
                    slide = 0f
                })
                if (alarm.snoozes < alarm.limit) {
                    Button({ control(RingService.SNOOZE) }, Modifier.heightIn(min = 56.dp)) {
                        Text("Posponer ${alarm.interval} min · ${alarm.limit - alarm.snoozes} restantes")
                    }
                }
            }
        }
    }
}
