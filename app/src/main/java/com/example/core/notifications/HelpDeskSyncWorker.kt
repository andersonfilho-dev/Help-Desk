package com.example.core.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.example.domain.model.AccountStatus
import com.example.domain.policy.RbacPolicy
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
        val notificationManager = LocalNotificationManager(applicationContext)

        var transientError = false

        // 1. Notificações direcionadas ao usuário (status, atribuição, comentários, comunicados, releases)
        when (val notifRes = repository.fetchNotifications(uid)) {
            is AppResult.Success -> notificationManager.syncAndNotify(uid, notifRes.data)
            is AppResult.Error -> if (!notifRes.isSessionExpired) transientError = true
        }

        // 2. Perfil em cache/remoto para saber papel (técnico/admin recebe alerta de novos chamados e chats)
        val profile = (repository.fetchOwnProfile(uid) as? AppResult.Success)?.data
            ?.also { sessionStore.saveCachedProfile(it) }
            ?: sessionStore.readCachedProfile()

        if (profile != null && profile.status == AccountStatus.APROVADO) {
            val isStaff = RbacPolicy.canAttendTickets(profile)
            if (isStaff) {
                when (val ticketsRes = repository.fetchTickets(profile)) {
                    is AppResult.Success -> notificationManager.syncTicketsAndNotify(uid, true, ticketsRes.data)
                    is AppResult.Error -> if (!ticketsRes.isSessionExpired) transientError = true
                }
            }

            when (val chatsRes = repository.fetchChatRooms(profile)) {
                is AppResult.Success -> notificationManager.syncChatRoomsAndNotify(
                    userId = uid,
                    displayName = profile.displayName,
                    rooms = chatsRes.data
                )
                is AppResult.Error -> if (!chatsRes.isSessionExpired) transientError = true
            }
        }

        if (transientError && runAttemptCount < 3) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "HelpDeskBackgroundSync"
        private const val IMMEDIATE_WORK_NAME = "HelpDeskImmediateSync"

        private fun networkConstraints(): Constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HelpDeskSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(networkConstraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun scheduleImmediateCheck(context: Context) {
            val request = OneTimeWorkRequestBuilder<HelpDeskSyncWorker>()
                .setConstraints(networkConstraints())
                .setInitialDelay(15, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        }
    }
}
