package com.example.core.notifications

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.core.security.SecureSessionStore
import com.example.data.remote.SupabaseClientFactory
import com.example.data.repository.HelpDeskRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

class HelpDeskFirebaseMessagingService : FirebaseMessagingService() {

    private val TAG = "HelpDeskFCM"
    private var notificationJob: Job? = null

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Novo token FCM: $token")
        registerTokenWithSupabase(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        Log.d(TAG, "Mensagem FCM recebida: ${message.data}")

        // Verifica se o app está em primeiro plano
        val isForeground = ProcessLifecycleOwner.get().lifecycle.currentState == Lifecycle.State.RESUMED

        if (isForeground) {
            // App em foreground: deixa o Supabase Realtime lidar ou processa localmente
            handleForegroundMessage(message)
        } else {
            // App em background/killed: exibe notificação do sistema
            showSystemNotification(message)
        }
    }

    private fun handleForegroundMessage(message: RemoteMessage) {
        // Em foreground, podemos apenas logar ou atualizar UI via broadcast
        val intent = Intent("com.example.helpdesk.FCM_MESSAGE_RECEIVED")
        intent.putExtra("message_data", message.data.toString())
        sendBroadcast(intent)
    }

    private fun showSystemNotification(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: "HELP DESK — 4º DSup"
        val body = message.notification?.body ?: message.data["body"] ?: "Nova notificação"

        // Dados extras para navegação
        val ticketId = message.data["ticket_id"]
        val eventType = message.data["event_type"] ?: "GENERIC"

        val intent = Intent(this, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (ticketId != null) {
                putExtra("notification_ticket_id", ticketId)
                putExtra("notification_event_type", eventType)
            }
        }

        val pendingIntent = androidx.core.app.TaskStackBuilder.create(this).run {
            addNextIntentWithParentStack(intent)
            getPendingIntent(0, androidx.core.app.TaskStackBuilder.PENDING_INTENT_IMMUTABLE)
        }

        val channelId = "helpdesk_notifications"
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE) // Não mostra conteúdo na tela bloqueada
            .build()

        NotificationManagerCompat.from(this).notify(
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            notification
        )
    }

    private fun registerTokenWithSupabase(token: String) {
        notificationJob?.cancel()
        notificationJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val sessionStore = SecureSessionStore(this@HelpDeskFirebaseMessagingService)
                val session = sessionStore.readSession()
                if (session != null) {
                    val okHttpClient = SupabaseClientFactory.createOkHttpClient()
                    val apiService = SupabaseClientFactory.createApiService(okHttpClient)
                    val repository = HelpDeskRepository(apiService, sessionStore, com.example.core.security.DeviceIdentifierProvider(sessionStore))
                    
                    // Registra/atualiza o token FCM no dispositivo do usuário
                    repository.registerFcmToken(session, token)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Erro ao registrar token FCM", e)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "helpdesk_notifications"
        const val FCM_TOKEN_KEY = "fcm_token"
    }
}