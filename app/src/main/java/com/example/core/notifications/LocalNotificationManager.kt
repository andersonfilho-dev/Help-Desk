package com.example.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.AppNotification
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NotificationCategory(val label: String) {
    ADMIN("Administração"),
    TICKETS("Chamados"),
    ACCOUNT("Conta e Avisos")
}

/**
 * 4 canais oficiais Android (Seção 12):
 * 1. Chamados
 * 2. Atendimento
 * 3. Comunicados
 * 4. Segurança da conta
 */
enum class NotificationChannelType(
    val channelId: String,
    val channelName: String,
    val description: String,
    val importance: Int
) {
    TICKETS(
        channelId = "helpdesk_tickets",
        channelName = "Chamados",
        description = "Abertura, atribuição de técnico, resolução e encerramento de chamados.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    SUPPORT(
        channelId = "helpdesk_support",
        channelName = "Atendimento",
        description = "Atualizações de status, solicitações de informação e respostas da equipe STI.",
        importance = NotificationManager.IMPORTANCE_DEFAULT
    ),
    ANNOUNCEMENTS(
        channelId = "helpdesk_announcements",
        channelName = "Comunicados",
        description = "Avisos institucionais autorizados e atualizações do aplicativo.",
        importance = NotificationManager.IMPORTANCE_HIGH
    ),
    ACCOUNT_SECURITY(
        channelId = "helpdesk_security",
        channelName = "Segurança da conta",
        description = "Aprovação ou alteração de cadastro, perfil de acesso e revogação de dispositivos.",
        importance = NotificationManager.IMPORTANCE_HIGH
    )
}

sealed interface NotificationDestination {
    data object AdminPanel : NotificationDestination
    data class TicketDetail(val ticketId: String) : NotificationDestination
    data class ChatRoom(val roomId: String) : NotificationDestination
    data object AppUpdate : NotificationDestination
    data object NotificationsCenter : NotificationDestination
    data object None : NotificationDestination
}

data class NotificationDeepLink(
    val eventType: String,
    val referenceId: String?,
    val notificationId: String?,
    val destination: NotificationDestination
)

data class PushNotificationPayload(
    val messageId: String,
    val notificationId: String?,
    val eventType: String,
    val title: String,
    val message: String,
    val referenceId: String?,
    val channelIdOverride: String? = null
)

/**
 * Preserva deep links de notificações push com segurança enquanto o usuário autentica.
 */
object PendingDeepLinkHolder {
    private val _pending = MutableStateFlow<NotificationDeepLink?>(null)
    val pending: StateFlow<NotificationDeepLink?> = _pending.asStateFlow()

    fun set(link: NotificationDeepLink?) {
        _pending.value = link
    }

    fun consume(): NotificationDeepLink? {
        val current = _pending.value
        _pending.value = null
        return current
    }
}

/**
 * Sinaliza ao ViewModel que uma notificação push chegou em primeiro plano para sincronizar dados reais.
 */
object PushRefreshBus {
    private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun notifyPushReceived() {
        _events.tryEmit(Unit)
    }
}

/**
 * Classificação determinística, deep links e sanitização de notificações (testável em JVM).
 */
object NotificationClassifier {

    fun categoryOf(eventType: String): NotificationCategory = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION", "TICKET_INTERNAL_NOTE", "TICKET_USER_REPLY" -> NotificationCategory.ADMIN
        "TICKET_CREATED",
        "TICKET_ASSIGNED",
        "TICKET_IN_PROGRESS",
        "TICKET_WAITING_USER",
        "TICKET_RESOLVED",
        "TICKET_CLOSED",
        "TICKET_STATUS_CHANGED",
        "TICKET_COMMENT",
        "CHAT_MESSAGE" -> NotificationCategory.TICKETS
        else -> NotificationCategory.ACCOUNT
    }

    fun channelFor(eventType: String): NotificationChannelType = when (eventType.trim().uppercase()) {
        "TICKET_CREATED",
        "TICKET_ASSIGNED",
        "TICKET_RESOLVED",
        "TICKET_CLOSED" -> NotificationChannelType.TICKETS

        "TICKET_STATUS_CHANGED",
        "TICKET_IN_PROGRESS",
        "TICKET_WAITING_USER",
        "TICKET_COMMENT",
        "TICKET_USER_REPLY",
        "TICKET_INTERNAL_NOTE" -> NotificationChannelType.SUPPORT

        "ADMIN_ANNOUNCEMENT",
        "APP_UPDATE" -> NotificationChannelType.ANNOUNCEMENTS

        "NEW_REGISTRATION",
        "ACCOUNT_APPROVED",
        "APPROVE",
        "REACTIVATE",
        "ACCOUNT_REJECTED",
        "REJECT",
        "ACCOUNT_SUSPENDED",
        "SUSPEND",
        "ROLE_CHANGED",
        "CHANGE_ROLE",
        "DEVICE_REVOKED",
        "REVOKE_DEVICE" -> NotificationChannelType.ACCOUNT_SECURITY

        else -> NotificationChannelType.SUPPORT
    }

    fun channelByIdOrEvent(channelId: String?, eventType: String): NotificationChannelType {
        val clean = channelId?.trim().orEmpty()
        return NotificationChannelType.entries.firstOrNull {
            it.channelId.equals(clean, ignoreCase = true)
        } ?: channelFor(eventType)
    }

    fun isHighPriority(eventType: String): Boolean = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION",
        "TICKET_CREATED",
        "TICKET_ASSIGNED",
        "TICKET_WAITING_USER",
        "TICKET_RESOLVED",
        "TICKET_USER_REPLY",
        "CHAT_MESSAGE",
        "ADMIN_ANNOUNCEMENT",
        "APP_UPDATE",
        "ACCOUNT_APPROVED",
        "ACCOUNT_REJECTED",
        "ACCOUNT_SUSPENDED",
        "DEVICE_REVOKED" -> true
        else -> false
    }

    fun badgeLabel(eventType: String): String = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION" -> "Cadastro"
        "TICKET_CREATED" -> "Novo Chamado"
        "TICKET_ASSIGNED" -> "Atribuição"
        "TICKET_IN_PROGRESS" -> "Em atendimento"
        "TICKET_WAITING_USER" -> "Aguardando você"
        "TICKET_RESOLVED" -> "Resolvido"
        "TICKET_CLOSED" -> "Encerrado"
        "TICKET_STATUS_CHANGED" -> "Status"
        "TICKET_COMMENT" -> "Resposta STI"
        "TICKET_USER_REPLY" -> "Resposta"
        "TICKET_INTERNAL_NOTE" -> "Nota Interna"
        "CHAT_MESSAGE" -> "Chat STI"
        "ADMIN_ANNOUNCEMENT" -> "Comunicado STI"
        "APP_UPDATE" -> "Atualização"
        "ACCOUNT_APPROVED", "APPROVE", "REACTIVATE" -> "Aprovado"
        "ACCOUNT_REJECTED", "REJECT" -> "Rejeitado"
        "ACCOUNT_SUSPENDED", "SUSPEND" -> "Suspenso"
        "ROLE_CHANGED", "CHANGE_ROLE" -> "Perfil"
        "DEVICE_REVOKED", "REVOKE_DEVICE" -> "Segurança"
        else -> "Alerta"
    }

    fun destinationFor(eventType: String, referenceId: String?): NotificationDestination {
        val type = eventType.trim().uppercase()
        val ref = referenceId?.trim().orEmpty()
        return when (type) {
            "NEW_REGISTRATION" -> NotificationDestination.AdminPanel
            "APP_UPDATE" -> NotificationDestination.AppUpdate
            "CHAT_MESSAGE" -> {
                if (ref.isNotBlank()) NotificationDestination.ChatRoom(ref) else NotificationDestination.NotificationsCenter
            }
            "TICKET_CREATED",
            "TICKET_ASSIGNED",
            "TICKET_IN_PROGRESS",
            "TICKET_WAITING_USER",
            "TICKET_RESOLVED",
            "TICKET_CLOSED",
            "TICKET_STATUS_CHANGED",
            "TICKET_COMMENT",
            "TICKET_USER_REPLY",
            "TICKET_INTERNAL_NOTE" -> {
                if (ref.isNotBlank()) NotificationDestination.TicketDetail(ref) else NotificationDestination.NotificationsCenter
            }
            "ADMIN_ANNOUNCEMENT",
            "ACCOUNT_APPROVED",
            "ACCOUNT_REJECTED",
            "ACCOUNT_SUSPENDED",
            "ROLE_CHANGED",
            "DEVICE_REVOKED" -> NotificationDestination.NotificationsCenter
            else -> NotificationDestination.None
        }
    }

    fun destinationFor(notification: AppNotification): NotificationDestination =
        destinationFor(notification.eventType, notification.referenceId)

    /**
     * Extrai deep link tanto de intents locais quanto de cliques em notificações FCM em segundo plano.
     */
    fun parseDeepLinkFromMap(data: Map<String, String?>): NotificationDeepLink? {
        val eventType = (data[LocalNotificationManager.EXTRA_EVENT_TYPE]
            ?: data["event_type"]
            ?: data["type"])?.trim().orEmpty()
        val referenceId = (data[LocalNotificationManager.EXTRA_REFERENCE_ID]
            ?: data["reference_id"]
            ?: data["ticket_id"])?.trim()?.takeIf { it.isNotBlank() }
        val notificationId = (data[LocalNotificationManager.EXTRA_NOTIFICATION_ID]
            ?: data["notification_id"])?.trim()?.takeIf { it.isNotBlank() }

        if (eventType.isBlank() && referenceId == null) return null

        val effectiveEvent = eventType.ifBlank {
            if (referenceId != null) "TICKET_STATUS_CHANGED" else "GENERAL"
        }
        val destination = destinationFor(effectiveEvent, referenceId)
        if (destination == NotificationDestination.None) return null
        return NotificationDeepLink(
            eventType = effectiveEvent,
            referenceId = referenceId,
            notificationId = notificationId,
            destination = destination
        )
    }

    fun parseDeepLinkFromBundle(extras: Bundle?): NotificationDeepLink? {
        if (extras == null || extras.isEmpty) return null
        val map = mutableMapOf<String, String?>()
        for (key in extras.keySet()) {
            val value = extras.get(key)
            if (value is String) {
                map[key] = value
            }
        }
        return parseDeepLinkFromMap(map)
    }

    /**
     * Garante texto seguro e conciso sem expor dados sensíveis em notificações.
     */
    fun sanitizePushBody(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return "Você recebeu uma nova atualização da equipe STI."
        val redacted = clean
            .replace(Regex("(?i)(password|senha|token|secret|bearer)\\s*[:=]\\s*\\S+"), "$1: [oculto]")
            .take(240)
        return redacted
    }
}

/**
 * Gerencia os 4 canais Android e exibe notificações push (FCM) e alertas locais deduplicados.
 */
class LocalNotificationManager(private val context: Context) {

    init {
        ensureChannels()
    }

    fun resetSession() {
        synchronized(dedupeLock) {
            deliveredIds.clear()
            seeded = false
            activeUserId = null
        }
    }

    fun hasSystemPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun syncAndNotify(userId: String, notifications: List<AppNotification>) {
        val freshUnread = synchronized(dedupeLock) {
            if (activeUserId != userId) {
                deliveredIds.clear()
                seeded = false
                activeUserId = userId
            }

            if (!seeded) {
                notifications.forEach { deliveredIds.add(it.id) }
                seeded = true
                return
            }

            val unread = notifications.filter { !it.isRead && it.id !in deliveredIds }
            unread.forEach { deliveredIds.add(it.id) }
            trimDeliveredCacheLocked()
            unread
        }

        if (freshUnread.isEmpty() || !hasSystemPermission()) return

        freshUnread.take(4).forEach { notif ->
            postNotification(
                PushNotificationPayload(
                    messageId = notif.id,
                    notificationId = notif.id,
                    eventType = notif.eventType,
                    title = notif.title,
                    message = notif.message,
                    referenceId = notif.referenceId
                )
            )
        }
    }

    /**
     * Exibe notificação push recebida pelo FirebaseMessagingService com deduplicação.
     */
    fun postPushNotification(payload: PushNotificationPayload): Boolean {
        val dedupeKey = payload.notificationId?.takeIf { it.isNotBlank() } ?: payload.messageId
        val alreadyDelivered = synchronized(dedupeLock) {
            if (dedupeKey in deliveredIds) {
                true
            } else {
                deliveredIds.add(dedupeKey)
                trimDeliveredCacheLocked()
                false
            }
        }
        if (alreadyDelivered || !hasSystemPermission()) return false
        postNotification(payload)
        return true
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        NotificationChannelType.entries.forEach { type ->
            val channel = NotificationChannel(
                type.channelId,
                type.channelName,
                type.importance
            ).apply {
                description = type.description
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postNotification(payload: PushNotificationPayload) {
        ensureChannels()
        val channelType = NotificationClassifier.channelByIdOrEvent(payload.channelIdOverride, payload.eventType)
        val priority = if (NotificationClassifier.isHighPriority(payload.eventType)) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EVENT_TYPE, payload.eventType)
            putExtra(EXTRA_REFERENCE_ID, payload.referenceId)
            putExtra(EXTRA_NOTIFICATION_ID, payload.notificationId)
        }
        val notificationKey = payload.notificationId?.takeIf { it.isNotBlank() } ?: payload.messageId
        val requestCode = notificationKey.hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val safeTitle = payload.title.trim().ifBlank { "HELP DESK — 4º DSup" }
        val safeBody = NotificationClassifier.sanitizePushBody(payload.message)

        // Versão pública discreta para tela bloqueada (sem dados sensíveis ou internos)
        val publicNotification = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("HELP DESK — 4º DSup")
            .setContentText("Nova atualização disponível no aplicativo.")
            .setAutoCancel(true)
            .build()

        val builder = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(safeTitle)
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setCategory(NotificationCompat.CATEGORY_STATUS)

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode, builder.build())
        }
    }

    companion object {
        const val EXTRA_EVENT_TYPE = "extra_notification_event_type"
        const val EXTRA_REFERENCE_ID = "extra_notification_reference_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        private val dedupeLock = Any()
        private val deliveredIds = linkedSetOf<String>()
        private var seeded = false
        private var activeUserId: String? = null

        private fun trimDeliveredCacheLocked() {
            if (deliveredIds.size > 500) {
                val overflow = deliveredIds.size - 300
                repeat(overflow) { deliveredIds.firstOrNull()?.let { deliveredIds.remove(it) } }
            }
        }
    }
}
