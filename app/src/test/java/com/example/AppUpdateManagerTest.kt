package com.example

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.core.update.AppUpdateManager
import com.example.core.update.UpdateDownloadState
import com.example.domain.model.AppRelease
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateManagerTest {

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun fakeApkBytes(): ByteArray {
        val header = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // PK\x03\x04 ZIP/APK magic header
        val payload = ByteArray(1024) { (it % 127).toByte() }
        return header + payload
    }

    private fun buildClientReturning(bytes: ByteArray, chunkSize: Long = Long.MAX_VALUE): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val rawBuffer = Buffer().write(bytes)
                val throttled: BufferedSource = object : ForwardingSource(rawBuffer) {
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        return super.read(sink, minOf(byteCount, chunkSize))
                    }
                }.buffer()

                val body = object : okhttp3.ResponseBody() {
                    override fun contentType() = "application/vnd.android.package-archive".toMediaType()
                    override fun contentLength() = bytes.size.toLong()
                    override fun source() = throttled
                }

                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            }
            .build()
    }

    @Test
    fun `downloads valid apk across fragmented chunks reports progress and verifies sha256`() = runBlocking {
        val apkBytes = fakeApkBytes()
        val expectedHash = sha256Hex(apkBytes)
        // Force 2-byte first chunk to verify multi-chunk PK\x03\x04 header assembly
        val client = buildClientReturning(apkBytes, chunkSize = 2L)
        val manager = AppUpdateManager(app, client)

        val release = AppRelease(
            id = "rel-2",
            versionCode = 2,
            versionName = "1.2",
            downloadUrl = "https://github.com/org/repo/releases/download/v1.2/helpdesk.apk",
            releaseNotes = "Melhorias",
            sha256Checksum = expectedHash
        )

        val progressEvents = mutableListOf<UpdateDownloadState.Downloading>()
        val result = manager.downloadAndVerifyRelease(release) { progressEvents += it }

        assertTrue("Expected download success, got ${result.exceptionOrNull()}", result.isSuccess)
        val ready = result.getOrThrow()
        assertEquals(apkBytes.size.toLong(), ready.totalBytes)
        assertTrue(ready.checksumVerified)
        assertEquals(expectedHash.take(12).uppercase(), ready.sha256Short)
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(1f, progressEvents.last().progress, 0.001f)
    }

    @Test
    fun `rejects html error payload and deletes temporary file`() = runBlocking {
        val htmlBytes = "<html><body>404 Not Found</body></html>".toByteArray()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(htmlBytes.toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        val manager = AppUpdateManager(app, client)
        val release = AppRelease(
            id = "rel-bad",
            versionCode = 3,
            versionName = "1.3",
            downloadUrl = "https://github.com/org/repo/releases/download/v1.3/helpdesk.apk"
        )

        val result = manager.downloadAndVerifyRelease(release) {}
        assertTrue(result.isFailure)
        assertFalse(File(app.cacheDir, "updates/helpdesk_v3.apk").exists())
    }

    @Test
    fun `rejects sha256 mismatch and discards corrupted apk`() = runBlocking {
        val apkBytes = fakeApkBytes()
        val client = buildClientReturning(apkBytes)
        val manager = AppUpdateManager(app, client)
        val release = AppRelease(
            id = "rel-corrupt",
            versionCode = 4,
            versionName = "1.4",
            downloadUrl = "https://github.com/org/repo/releases/download/v1.4/helpdesk.apk",
            sha256Checksum = "0000000000000000000000000000000000000000000000000000000000000000"
        )

        val result = manager.downloadAndVerifyRelease(release) {}
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertFalse(File(app.cacheDir, "updates/helpdesk_v4.apk").exists())
    }

    @Test
    fun `openExternalReleaseDownload launches ACTION_VIEW for https and blocks http`() {
        val manager = AppUpdateManager(app, OkHttpClient())
        assertFalse(manager.openExternalReleaseDownload("http://example.com/helpdesk.apk"))

        val url = "https://github.com/org/repo/releases/download/v1.2/helpdesk.apk"
        assertTrue(manager.openExternalReleaseDownload(url))

        val started = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(url, started.dataString)
        assertTrue((started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun `restartApplication dispatches clean restart task intent and schedules termination`() {
        var terminated = false
        val manager = AppUpdateManager(
            context = app,
            okHttpClient = OkHttpClient(),
            scheduleTerminate = { action -> action() },
            processTerminator = { terminated = true }
        )

        val dispatched = manager.restartApplication()
        assertTrue(dispatched)
        assertTrue(terminated)

        val started = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertTrue((started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((started.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0)
    }

    @Test
    fun `verifyRemoteApk validates https zip apk header and computes sha256`() = runBlocking {
        val apkBytes = fakeApkBytes()
        val expectedHash = sha256Hex(apkBytes)
        val manager = AppUpdateManager(app, buildClientReturning(apkBytes))

        val badScheme = manager.verifyRemoteApk("http://example.com/release.apk")
        assertTrue(badScheme.isFailure)

        val verified = manager.verifyRemoteApk("https://github.com/org/repo/releases/download/v2.0/app.apk")
        assertTrue(verified.isSuccess)
        val info = verified.getOrThrow()
        assertEquals(apkBytes.size.toLong(), info.sizeBytes)
        assertEquals(expectedHash, info.sha256Hex)
    }
}
