package com.example.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data object Checking : UpdateDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadState
    data class ReadyToInstall(
        val totalBytes: Long,
        val sha256Short: String,
        val checksumVerified: Boolean
    ) : UpdateDownloadState
    data class HandedOffToSystem(val downloadUrl: String) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

data class RemoteApkCheckResult(
    val sizeBytes: Long,
    val sha256Hex: String
)

/**
 * Gerencia verificação de integridade, download em cache com progresso em tempo real,
 * abertura segura da atualização via navegador/instalador do sistema (sem permissões restritas)
 * e reinicialização limpa do aplicativo.
 */
class AppUpdateManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val scheduleTerminate: (() -> Unit) -> Unit = { terminate ->
        Handler(Looper.getMainLooper()).postDelayed(terminate, 200L)
    },
    private val processTerminator: () -> Unit = {
        Process.killProcess(Process.myPid())
    }
) {
    suspend fun downloadAndVerifyRelease(
        release: AppRelease,
        onProgress: (UpdateDownloadState.Downloading) -> Unit
    ): Result<UpdateDownloadState.ReadyToInstall> = withContext(Dispatchers.IO) {
        if (!AppUpdatePolicy.isSafeDownloadUrl(release.downloadUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("URL de atualização inválida. Apenas links HTTPS são aceitos.")
            )
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }

        val targetFile = File(updatesDir, "helpdesk_v${release.versionCode}.apk")
        val request = Request.Builder()
            .url(release.downloadUrl.trim())
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        "Falha ao baixar pacote (HTTP ${response.code}). Verifique o link da release."
                    )
                }
                val body = response.body
                    ?: throw IllegalStateException("Resposta vazia ao baixar atualização.")
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportedBytes = 0L
                val buffer = ByteArray(16 * 1024)
                val headerBytes = ByteArray(4)
                var headerFilled = 0
                var headerChecked = false

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break

                            if (!headerChecked) {
                                val needed = 4 - headerFilled
                                val toCopy = minOf(read, needed)
                                System.arraycopy(buffer, 0, headerBytes, headerFilled, toCopy)
                                headerFilled += toCopy
                                if (headerFilled == 4) {
                                    if (!isValidApkZipHeader(headerBytes)) {
                                        throw IllegalStateException(
                                            "O link informado não retornou um arquivo APK válido."
                                        )
                                    }
                                    headerChecked = true
                                }
                            }

                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val shouldReport = downloaded - lastReportedBytes >= PROGRESS_STEP_BYTES ||
                                (totalBytes > 0L && downloaded >= totalBytes) ||
                                lastReportedBytes == 0L
                            if (shouldReport) {
                                lastReportedBytes = downloaded
                                val progress = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                                onProgress(
                                    UpdateDownloadState.Downloading(
                                        progress = progress,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes
                                    )
                                )
                            }
                        }
                    }
                }

                if (downloaded < 4L || !headerChecked) {
                    throw IllegalStateException("O arquivo baixado está vazio ou incompleto.")
                }

                val computedHex = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = release.sha256Checksum?.trim()?.lowercase().orEmpty()
                if (expected.isNotBlank() && computedHex != expected) {
                    targetFile.delete()
                    throw SecurityException(
                        "Falha na verificação SHA-256 do pacote. Download descartado por segurança."
                    )
                }

                UpdateDownloadState.ReadyToInstall(
                    totalBytes = downloaded,
                    sha256Short = computedHex.take(12).uppercase(),
                    checksumVerified = expected.isNotBlank()
                )
            }
        }.onFailure {
            runCatching { targetFile.delete() }
        }
    }

    suspend fun verifyRemoteApk(downloadUrl: String): Result<RemoteApkCheckResult> = withContext(Dispatchers.IO) {
        if (!AppUpdatePolicy.isSafeDownloadUrl(downloadUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("Link inválido. Informe uma URL HTTPS direta para o APK.")
            )
        }
        val request = Request.Builder()
            .url(downloadUrl.trim())
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Servidor retornou HTTP ${response.code} ao verificar o APK.")
                }
                val body = response.body ?: throw IllegalStateException("Resposta vazia ao verificar o link.")
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                val headerBytes = ByteArray(4)
                var headerFilled = 0
                var headerChecked = false
                var totalRead = 0L

                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        if (!headerChecked) {
                            val needed = 4 - headerFilled
                            val toCopy = minOf(read, needed)
                            System.arraycopy(buffer, 0, headerBytes, headerFilled, toCopy)
                            headerFilled += toCopy
                            if (headerFilled == 4) {
                                if (!isValidApkZipHeader(headerBytes)) {
                                    throw IllegalStateException("O link informado não aponta para um arquivo APK válido.")
                                }
                                headerChecked = true
                            }
                        }
                        digest.update(buffer, 0, read)
                        totalRead += read
                    }
                }
                if (totalRead < 4L || !headerChecked) {
                    throw IllegalStateException("Arquivo APK vazio ou corrompido.")
                }
                val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                RemoteApkCheckResult(sizeBytes = totalRead, sha256Hex = shaHex)
            }
        }
    }

    /**
     * Abre o link HTTPS da release no navegador/gerenciador de downloads do Android
     * (compatível com as políticas do Google Play, sem solicitar REQUEST_INSTALL_PACKAGES).
     */
    fun openExternalReleaseDownload(downloadUrl: String): Boolean {
        if (!AppUpdatePolicy.isSafeDownloadUrl(downloadUrl)) return false
        val uri = Uri.parse(downloadUrl.trim())
        val primaryIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(primaryIntent)
            true
        }.recoverCatching {
            val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Reinicia a Activity principal limpando toda a pilha atual com API oficial do Android
     * (Intent.makeRestartActivityTask) e encerramento seguro após o disparo do Intent.
     */
    fun restartApplication(): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return false
        val component = launchIntent.component
        val restartIntent = if (component != null) {
            Intent.makeRestartActivityTask(component)
        } else {
            launchIntent.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        }
        return runCatching {
            context.startActivity(restartIntent)
            scheduleTerminate(processTerminator)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val PROGRESS_STEP_BYTES = 64L * 1024L

        internal fun isValidApkZipHeader(bytes: ByteArray): Boolean {
            return bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() &&
                bytes[3] == 0x04.toByte()
        }
    }
}
