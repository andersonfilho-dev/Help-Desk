package com.example.core.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class HelpDeskSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sessionStore = SecureSessionStore(applicationContext)
        if (!sessionStore.isRememberUserEnabled()) {
            return@withContext Result.success()
        }
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?: return@withContext Result.success()

        val deviceProvider = DeviceIdentifierProvider(sessionStore)
        val repository = HelpDeskRepository(applicationContext, sessionStore, deviceProvider)

        val res = repository.fetchNotifications(uid)
        if (res is AppResult.Success) {
            val notificationManager = LocalNotificationManager(applicationContext)
            notificationManager.syncAndNotify(uid, res.data)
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
