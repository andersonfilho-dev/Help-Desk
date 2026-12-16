package com.example.core.notifications

import android.util.Log
import com.example.core.network.SupabaseConfig
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.remote.DeviceTokenUpsertDto
import com.example.data.remote.SupabaseClientFactory
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Serviço oficial Firebase Cloud Messaging (FCM) do HELP DESK — 4º DSup.
 * - Recebe e exibe notificações push em primeiro plano (e data-only em segundo plano).
 * - Persiste e sincroniza renovações de token FCM em public.device_tokens no Supabase.
 * - Nunca contém credenciais administrativas do Firebase.
 */
class HelpDeskFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return

        serviceScope.launch {
            runCatching {
                val sessionStore = SecureSessionStore(applicationContext)
                sessionStore.saveFcmToken(cleanToken)

                if (!SupabaseConfig.isConfigured) return@runCatching
                val okHttp = SupabaseClientFactory.createOkHttpClient()
                val api = SupabaseClientFactory.createApiService(okHttp)
                val deviceProvider = DeviceIdentifierProvider(sessionStore)
                val repository = com.example.data.repository.HelpDeskRepository(api, sessionStore, deviceProvider)

                val aliveRes = repository.keepSessionAlive()
                val session = (aliveRes as? com.example.data.repository.AppResult.Success)?.data
                    ?: return@runCatching

                val syncRes = repository.registerFcmDeviceToken(session, cleanToken)
                if (syncRes is com.example.data.repository.AppResult.Error) {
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
            ?: "TICKET_STATUS_CHANGED"
        val referenceId = data["reference_id"]
            ?: data["ticket_id"]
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
