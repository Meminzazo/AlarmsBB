package com.meminzazo.alarmsbb.presentation

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.meminzazo.alarmsbb.data.update.GitHubUpdates
import com.meminzazo.alarmsbb.data.update.UpdateProblem
import com.meminzazo.alarmsbb.domain.model.Release
import kotlinx.coroutines.*

@Composable
internal fun UpdateSection(check: () -> Unit) {
    val context = LocalContext.current
    val current = remember { GitHubUpdates.installed(context) }
    HorizontalDivider()
    Text("AlarmsBB · $current", style = MaterialTheme.typography.titleMedium)
    Text("Al abrir la app se consultan las versiones públicas de GitHub. La descarga requiere tu confirmación.")
    OutlinedButton(check, Modifier.fillMaxWidth()) { Text("Buscar actualizaciones") }
}

@Composable
internal fun UpdatePrompt(request: Int, canShow: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Release?>(null) }
    var message by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<Job?>(null) }
    var downloaded by remember { mutableStateOf<Uri?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(request) {
        val manual = request > 0
        dismissed = false
        checking = true
        message = if (manual) "Consultando GitHub…" else ""
        release = null
        downloaded = null
        try {
            release = GitHubUpdates.check(GitHubUpdates.installed(context))
            message = if (manual && release == null) "Ya tienes la última versión disponible." else ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (manual) message = (e as? UpdateProblem)?.message ?: "No se pudo consultar GitHub. Revisa tu conexión."
        } finally {
            checking = false
        }
    }
    if (!canShow || dismissed || (release == null && message.isEmpty())) return
    val item = release
    fun close() {
        dismissed = true
        download?.cancel()
    }
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(if (item == null) "Actualizaciones" else "AlarmsBB ${item.tag}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (item != null) {
                    Text("GitHub · ${Release.REPO} · ${(item.size + 1048575) / 1048576} MB")
                    if (item.notes.isNotBlank()) Text(item.notes)
                    Text("Android te pedirá confirmar la instalación.")
                }
                if (checking || download != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotEmpty()) Text(message)
            }
        },
        confirmButton = {
            if (item != null) Button(enabled = download == null, onClick = {
                download = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        message = "Descargando y verificando…"
                        val file = downloaded ?: GitHubUpdates.download(context.applicationContext, item)
                        downloaded = file
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            message = "Autoriza a AlarmsBB para instalar aplicaciones. Regresa y pulsa Instalar."
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                "package:${context.packageName}".toUri()))
                        } else {
                            GitHubUpdates.install(context, file)
                            dismissed = true
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        downloaded = null
                        message = (e as? UpdateProblem)?.message ?: "No se pudo completar la actualización. Inténtalo de nuevo."
                    } finally {
                        download = null
                    }
                }
                download?.start()
            }) { Text(if (downloaded == null) "Descargar" else "Instalar") }
        },
        dismissButton = { TextButton(::close) { Text(if (checking || download != null) "Cancelar" else "Cerrar") } }
    )
}
