package com.meminzazo.alarmsbb.presentation

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.meminzazo.alarmsbb.alarm.AlarmScheduler
import com.meminzazo.alarmsbb.domain.model.AlarmAccess

internal val samsungDevice = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

private fun Context.appSettings(action: String) = Intent(action, "package:$packageName".toUri())

private fun Context.openSettings(intent: Intent) {
    runCatching { startActivity(intent) }.recoverCatching {
        startActivity(appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
    }.onFailure {
        Toast.makeText(this, "Abre Ajustes → Aplicaciones → AlarmsBB.", Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun AlarmSetup(access: AlarmAccess, refresh: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var rationale by rememberSaveable { mutableStateOf(false) }
    var openDetails by rememberSaveable { mutableStateOf(false) }
    val post = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
    val notificationRequest = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        openDetails = !granted && post != null && activity?.shouldShowRequestPermissionRationale(post) != true
        refresh()
    }

    fun requestNotifications() {
        when {
            post != null && context.checkSelfPermission(post) != PackageManager.PERMISSION_GRANTED -> {
                when {
                    activity?.shouldShowRequestPermissionRationale(post) == true -> rationale = true
                    openDetails -> context.openSettings(context.appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
                    else -> notificationRequest.launch(post)
                }
            }
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() ->
                context.openSettings(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, AlarmScheduler.CHANNEL))
            else -> context.openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }

    if (rationale) {
        AlertDialog(onDismissRequest = { rationale = false },
            title = { Text("Permitir notificaciones") },
            text = { Text("Usamos la notificación para que puedas apagar o posponer la alarma con el teléfono bloqueado.") },
            confirmButton = {
                TextButton({
                    rationale = false
                    if (post != null) notificationRequest.launch(post)
                }) { Text("Continuar") }
            },
            dismissButton = { TextButton({ rationale = false }) { Text("Cancelar") } })
        return
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Prepara tu despertador") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (access.canSchedule) "Permisos de programación activos."
                    else "Puedes guardar tus alarmas. Para programarlas, activa las notificaciones y las alarmas exactas.")
                AccessItem("Notificaciones", access.notifications,
                    if (openDetails) "Abrir ajustes de la app" else "Permitir notificaciones", ::requestNotifications)
                AccessItem("Alarmas exactas", access.exact, "Permitir alarmas exactas") {
                    if (Build.VERSION.SDK_INT >= 31)
                        context.openSettings(context.appSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                }
                HorizontalDivider()
                AccessItem("Pantalla completa", access.fullScreen, "Permitir pantalla completa") {
                    if (Build.VERSION.SDK_INT >= 34)
                        context.openSettings(context.appSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))
                }
                if (!access.fullScreen) Text("Opcional. Permite ver los controles sobre la pantalla bloqueada.")
                HorizontalDivider()
                Text("Batería · ${access.batteryStatus}", fontWeight = FontWeight.Bold)
                if (access.restricted) Text("Android puede impedir que suenen las alarmas. En Batería, elige Sin restricciones.",
                    color = MaterialTheme.colorScheme.error)
                else if (!access.batteryExempt) Text("Para reducir el riesgo de suspensión, busca AlarmsBB en la lista de todas las apps y elige No optimizar. Puede aumentar el consumo de batería.")
                if (access.restricted || !access.batteryExempt) {
                    OutlinedButton(onClick = {
                        context.openSettings(if (access.restricted)
                            context.appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }) { Text("Revisar batería") }
                }
                if (samsungDevice) {
                    Text("Evitar la suspensión en Samsung", fontWeight = FontWeight.Bold)
                    Text("En Ajustes → Cuidado del dispositivo → Batería → Límites de uso en segundo plano, quita AlarmsBB de las listas de suspensión y suspensión profunda. En Aplicaciones sin autosuspensión, pulsa + y agrega AlarmsBB.")
                    Text("Solo tú puedes comprobar esta lista. Los nombres pueden variar según tu versión de One UI.")
                    TextButton({ context.openSettings(Intent(Settings.ACTION_SETTINGS)) }) { Text("Abrir ajustes del teléfono") }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(if (access.canSchedule && !access.restricted) "Listo" else "Más tarde") } }
    )
}

@Composable
private fun AccessItem(name: String, granted: Boolean, action: String, request: () -> Unit) {
    if (granted) Text("✓  $name",
        fontWeight = FontWeight.Medium)
    else OutlinedButton(request, Modifier.fillMaxWidth()) { Text(action) }
}
