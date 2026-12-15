package com.example.core.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.network.SupabaseConfig
import com.example.core.security.SecureSessionStore
import com.example.data.remote.SupabaseClientFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class HelpDeskSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.success()

        val sessionStore = SecureSessionStore(applicationContext)
        val session = sessionStore.readSession() ?: return@withContext Result.success()
        val nowSec = System.currentTimeMillis() / 1000L
        if (session.expiresAtEpochSec < nowSec) {
            return@withContext Result.success()
        }

        val okHttpClient = SupabaseClientFactory.createOkHttpClient()
        val api = SupabaseClientFactory.createApiService(okHttpClient)

        val resp = runCatching {
            api.getNotifications(bearer = "Bearer ${session.accessToken}", limit = 15)
        }.getOrNull()

        if (resp != null && resp.isSuccessful) {
            val notifications = resp.body().orEmpty().map { it.toDomain() }
            val notificationManager = LocalNotificationManager(applicationContext)
            notificationManager.syncAndNotify(session.userId, notifications)
        }

        Result.success()
    }

    companion object {
        private const val WORK_NAME = "HelpDeskBackgroundSync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HelpDeskSyncWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
