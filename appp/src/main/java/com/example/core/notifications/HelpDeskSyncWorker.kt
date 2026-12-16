package com.example.core.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.network.SupabaseConfig
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.remote.SupabaseClientFactory
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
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
        if (!sessionStore.isRememberUserEnabled()) {
            return@withContext Result.success()
        }
        val savedSession = sessionStore.readSession() ?: return@withContext Result.success()

        val okHttpClient = SupabaseClientFactory.createOkHttpClient()
        val api = SupabaseClientFactory.createApiService(okHttpClient)
        val deviceProvider = DeviceIdentifierProvider(sessionStore)
        val repository = HelpDeskRepository(api, sessionStore, deviceProvider)

        // Mantém a sessão renovada proativamente em segundo plano (com mutex compartilhado)
        // para que o usuário com "Lembrar usuário" ativo nunca seja desconectado com o tempo.
        val activeSession = when (val alive = repository.keepSessionAlive()) {
            is AppResult.Success -> alive.data ?: return@withContext Result.success()
            is AppResult.Error -> {
                if (alive.isSessionExpired) return@withContext Result.success()
                savedSession
            }
        }

        val resp = runCatching {
            api.getNotifications(bearer = "Bearer ${activeSession.accessToken}", limit = 15)
        }.getOrNull()

        if (resp != null && resp.isSuccessful) {
            val notifications = resp.body().orEmpty().map { it.toDomain() }
            val notificationManager = LocalNotificationManager(applicationContext)
            notificationManager.syncAndNotify(activeSession.userId, notifications)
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

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
