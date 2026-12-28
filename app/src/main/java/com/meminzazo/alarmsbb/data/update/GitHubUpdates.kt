package com.meminzazo.alarmsbb.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.meminzazo.alarmsbb.domain.model.Release
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal class UpdateProblem(message: String) : Exception(message)

internal object GitHubUpdates {
    private const val API = "https://api.github.com/repos/${Release.REPO}/releases/latest"
    private val mutex = Mutex()

    fun installed(context: Context) =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    suspend fun check(current: String): Release? = withContext(Dispatchers.IO) {
        val output = ByteArrayOutputStream()
        transfer(API, output, 1024L * 1024)
        val data = JSONObject(output.toString("UTF-8"))
        val tag = data.getString("tag_name")
        if (data.optBoolean("draft") || data.optBoolean("prerelease") || !Release.newer(tag, current))
            return@withContext null

        val assets = data.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.singleOrNull {
            it.optString("state") == "uploaded" && it.optString("name").endsWith(".apk", true)
        } ?: throw UpdateProblem("La versión publicada debe tener un único APK.")
        val url = apk.getString("browser_download_url")
        val size = apk.getLong("size")
        val digest = if (apk.isNull("digest")) null else apk.getString("digest")
        if (!Release.validApk(url, tag, size, digest))
            throw UpdateProblem("El APK de esta versión no cumple los requisitos de descarga.")
        Release(tag, if (data.isNull("body")) "" else data.getString("body").take(3500), url, size, digest)
    }

    private suspend fun transfer(source: String, output: OutputStream, limit: Long, hash: MessageDigest? = null): Long {
        var url = source
        repeat(5) {
            currentCoroutineContext().ensureActive()
            val connection = URL(url).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 25_000
                connection.setRequestProperty("User-Agent", "AlarmsBB-Android")
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (connection.responseCode) {
                    200 -> {
                        val bytes = ByteArray(32 * 1024)
                        var total = 0L
                        connection.inputStream.use { input ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val length = input.read(bytes)
                                if (length < 0) break
                                total += length
                                if (total > limit) throw UpdateProblem("La descarga excede el tamaño permitido.")
                                hash?.update(bytes, 0, length)
                                output.write(bytes, 0, length)
                            }
                        }
                        return total
                    }
                    301, 302, 303, 307, 308 -> {
                        val target = connection.getHeaderField("Location").orEmpty()
                        if (source == API || !Release.trustedDownload(target))
                            throw UpdateProblem("GitHub devolvió un destino no autorizado.")
                        url = target
                    }
                    404 -> throw UpdateProblem("No se encontró una publicación pública disponible.")
                    else -> throw UpdateProblem("GitHub no está disponible. Inténtalo más tarde.")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw UpdateProblem("Demasiadas redirecciones.")
    }

    private fun signers(info: PackageInfo) = info.signingInfo?.apkContentsSigners?.toSet().orEmpty()

    private fun verify(context: Context, file: File, release: Release) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateProblem("No se pudo verificar el paquete.")
        if (candidate.packageName != context.packageName ||
            candidate.longVersionCode <= installed.longVersionCode ||
            Release.version(candidate.versionName.orEmpty()) != Release.version(release.tag))
            throw UpdateProblem("La aplicación o la versión del APK no coincide.")
        val current = signers(installed)
        if (current.isEmpty() || current != signers(candidate))
            throw UpdateProblem("La firma no coincide con la aplicación instalada. Se canceló la actualización.")
    }

    suspend fun download(context: Context, release: Release): Uri = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(Release.validApk(release.url, release.tag, release.size, release.digest))
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val temp = File.createTempFile("release-", ".apk", context.cacheDir)
            try {
                val hash = MessageDigest.getInstance("SHA-256")
                val bytes = temp.outputStream().buffered().use { transfer(release.url, it, release.size, hash) }
                val actual = hash.digest().joinToString("") { "%02x".format(it) }
                if (bytes != release.size || (release.digest != null &&
                    !release.digest.equals("sha256:$actual", ignoreCase = true)))
                    throw UpdateProblem("La descarga no coincide con el archivo publicado.")
                verify(context, temp, release)
                currentCoroutineContext().ensureActive()
                val file = File(dir, "AlarmsBB-$actual.apk")
                check(temp.renameTo(file))
                dir.listFiles()?.filter { it != file && it.name.endsWith(".apk") }?.forEach { it.delete() }
                FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            } finally {
                temp.delete()
            }
        }
    }

    fun install(context: Context, uri: Uri) {
        require(uri.authority == "${context.packageName}.updates")
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
