package com.example.core.notifications

import android.util.Log
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Serviço oficial Firebase Cloud Messaging (FCM) do HELP DESK — 4º DSup.
 * - Recebe e exibe notificações push em primeiro plano e data-only em segundo plano/app fechado.
 * - Persiste deduplicação junto ao LocalNotificationManager para evitar alertas duplicados.
 * - Renova e sincroniza o token FCM na coleção user_devices no Firestore.
 */
class HelpDeskFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return

        serviceScope.launch {
            runCatching {
                val sessionStore = SecureSessionStore(applicationContext)
                sessionStore.saveFcmToken(cleanToken)

                val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                    ?: return@runCatching
                val deviceProvider = DeviceIdentifierProvider(sessionStore)
                val repository = HelpDeskRepository(applicationContext, sessionStore, deviceProvider)

                val syncRes = repository.registerFcmDeviceToken(uid, cleanToken)
                if (syncRes is AppResult.Error) {
                    Log.w(TAG, "Falha ao sincronizar novo token FCM: ${syncRes.message}")
                }
            }.onFailure { err ->
                Log.w(TAG, "Erro ao processar onNewToken: ${err.message}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val notif = remoteMessage.notification

        val eventType = data["event_type"]
            ?: data[LocalNotificationManager.EXTRA_EVENT_TYPE]
            ?: data["type"]
            ?: "TICKET_STATUS_CHANGED"
        val referenceId = data["reference_id"]
            ?: data["ticket_id"]
            ?: data["room_id"]
            ?: data[LocalNotificationManager.EXTRA_REFERENCE_ID]
        val notificationId = data["notification_id"]
            ?: data[LocalNotificationManager.EXTRA_NOTIFICATION_ID]
        val channelId = data["channel_id"]
        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: notif?.title?.takeIf { it.isNotBlank() }
            ?: "HELP DESK — 4º DSup"
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: data["message"]?.takeIf { it.isNotBlank() }
            ?: notif?.body?.takeIf { it.isNotBlank() }
            ?: "Nova atualização disponível no HELP DESK — 4º DSup."

        val payload = PushNotificationPayload(
            messageId = remoteMessage.messageId ?: "fcm_${System.currentTimeMillis()}",
            notificationId = notificationId,
            eventType = eventType,
            title = title,
            message = body,
            referenceId = referenceId,
            channelIdOverride = channelId
        )

        val localManager = LocalNotificationManager(applicationContext)
        localManager.postPushNotification(payload)
        PushRefreshBus.notifyPushReceived()
    }

    companion object {
        private const val TAG = "HelpDeskFCM"
    }
}
