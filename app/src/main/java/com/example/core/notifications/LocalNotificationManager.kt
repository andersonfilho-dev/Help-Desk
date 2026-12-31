package com.example.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.AppNotification
import com.example.domain.model.ChatRoom
import com.example.domain.model.Ticket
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
 * 4 canais oficiais Android com alerta sonoro, vibração e banner (heads-up):
 * 1. Chamados
 * 2. Atendimento & Chat (v2 para elevar importância em aparelhos já instalados)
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
        channelId = "helpdesk_support_v2",
        channelName = "Atendimento e Chat",
        description = "Atualizações de status, mensagens de chat em tempo real e respostas da equipe STI.",
        importance = NotificationManager.IMPORTANCE_HIGH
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
 * Controla qual tela de detalhe está aberta no momento para evitar alertas redundantes
 * enquanto o usuário já está lendo aquele mesmo chat ou chamado.
 */
object ActiveScreenTracker {
    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var activeChatRoomId: String? = null

    @Volatile
    var activeTicketId: String? = null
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
        "TICKET_INTERNAL_NOTE",
        "CHAT_MESSAGE" -> NotificationChannelType.SUPPORT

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
        if (clean.equals("helpdesk_support", ignoreCase = true)) {
            return NotificationChannelType.SUPPORT
        }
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
        "TICKET_CLOSED",
        "TICKET_STATUS_CHANGED",
        "TICKET_COMMENT",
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
            ?: data["ticket_id"]
            ?: data["room_id"])?.trim()?.takeIf { it.isNotBlank() }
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
        return clean
            .replace(Regex("(?i)(password|senha|token|secret|bearer)\\s*[:=]\\s*\\S+"), "$1: [oculto]")
            .take(240)
    }
}

/**
 * Gerencia os 4 canais Android e exibe notificações push (FCM) e alertas locais
 * com deduplicação persistida em SharedPreferences para sobreviver ao encerramento do app.
 */
class LocalNotificationManager(private val context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        ensureChannels()
    }

    fun resetSession() {
        synchronized(dedupeLock) {
            inMemoryUserId = null
            prefs.edit().clear().apply()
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

    /**
     * Verifica tanto a permissão em tempo de execução (API 33+) quanto o toggle do sistema
     * nas configurações do Android (API 24+).
     */
    fun areNotificationsEnabled(): Boolean {
        return hasSystemPermission() && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun isChannelBlocked(channelType: NotificationChannelType): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(channelType.channelId) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    fun hasAnyBlockedChannel(): Boolean {
        return NotificationChannelType.entries.any { isChannelBlocked(it) }
    }

    fun syncAndNotify(userId: String, notifications: List<AppNotification>): Int {
        val freshUnread = synchronized(dedupeLock) {
            ensureActiveUserLocked(userId)

            val seeded = prefs.getBoolean(KEY_NOTIFS_SEEDED, false)
            val delivered = readSetLocked(KEY_DELIVERED_IDS)

            if (!seeded) {
                notifications.forEach { delivered.add(it.id) }
                trimSet(delivered, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putBoolean(KEY_NOTIFS_SEEDED, true)
                    .putString(KEY_DELIVERED_IDS, encodeSet(delivered))
                    .apply()
                return 0
            }

            val unread = notifications.filter { !it.isRead && it.id !in delivered }
            if (unread.isNotEmpty()) {
                unread.forEach { delivered.add(it.id) }
                trimSet(delivered, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putString(KEY_DELIVERED_IDS, encodeSet(delivered))
                    .apply()
            }
            unread
        }

        if (freshUnread.isEmpty() || !areNotificationsEnabled()) return 0

        var posted = 0
        freshUnread.take(MAX_BATCH_POST).forEach { notif ->
            val skipActiveTicket = ActiveScreenTracker.isAppInForeground &&
                !notif.referenceId.isNullOrBlank() &&
                notif.referenceId == ActiveScreenTracker.activeTicketId &&
                notif.eventType.trim().uppercase() == "TICKET_COMMENT"
            val skipActiveChat = ActiveScreenTracker.isAppInForeground &&
                !notif.referenceId.isNullOrBlank() &&
                notif.referenceId == ActiveScreenTracker.activeChatRoomId &&
                notif.eventType.trim().uppercase() == "CHAT_MESSAGE"
            if (!skipActiveTicket && !skipActiveChat) {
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
                posted++
            }
        }
        return posted
    }

    /**
     * Gera alertas locais diretamente nos aparelhos da equipe STI quando um usuário comum
     * abre um novo chamado (pois regras zero-trust impedem usuários comuns de gravar
     * notificações nas caixas de entrada de outros usuários).
     */
    fun syncTicketsAndNotify(
        userId: String,
        isStaff: Boolean,
        tickets: List<Ticket>
    ): Int {
        if (!isStaff) return 0
        val newTickets = synchronized(dedupeLock) {
            ensureActiveUserLocked(userId)
            val seeded = prefs.getBoolean(KEY_TICKETS_SEEDED, false)
            val seenIds = readSetLocked(KEY_SEEN_TICKET_IDS)

            if (!seeded) {
                tickets.forEach { seenIds.add(it.id) }
                trimSet(seenIds, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putBoolean(KEY_TICKETS_SEEDED, true)
                    .putString(KEY_SEEN_TICKET_IDS, encodeSet(seenIds))
                    .apply()
                return 0
            }

            val added = tickets.filter { it.id !in seenIds }
            if (added.isNotEmpty()) {
                added.forEach { seenIds.add(it.id) }
                trimSet(seenIds, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putString(KEY_SEEN_TICKET_IDS, encodeSet(seenIds))
                    .apply()
            }
            added.filter { it.requesterId != userId && !it.status.isClosedOrDone }
        }

        if (newTickets.isEmpty() || !areNotificationsEnabled()) return 0

        var posted = 0
        newTickets.take(MAX_BATCH_POST).forEach { ticket ->
            postNotification(
                PushNotificationPayload(
                    messageId = "ticket_new_${ticket.id}",
                    notificationId = "ticket_new_${ticket.id}",
                    eventType = "TICKET_CREATED",
                    title = "Novo chamado ${ticket.protocol}",
                    message = "${ticket.requesterName} (${ticket.sector}): ${ticket.title}",
                    referenceId = ticket.id
                )
            )
            posted++
        }
        return posted
    }

    /**
     * Detecta novas mensagens em salas de chat (Atendimento rápido ou Equipe STI)
     * e dispara alerta local mesmo quando o app estava fechado.
     */
    fun syncChatRoomsAndNotify(
        userId: String,
        displayName: String,
        rooms: List<ChatRoom>
    ): Int {
        val updatedRooms = synchronized(dedupeLock) {
            ensureActiveUserLocked(userId)
            val seeded = prefs.getBoolean(KEY_CHATS_SEEDED, false)
            val seenVersions = readSetLocked(KEY_SEEN_CHAT_VERSIONS)

            fun roomKey(room: ChatRoom): String = "${room.id}:${room.messageCount}"

            if (!seeded) {
                rooms.forEach { seenVersions.add(roomKey(it)) }
                trimSet(seenVersions, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putBoolean(KEY_CHATS_SEEDED, true)
                    .putString(KEY_SEEN_CHAT_VERSIONS, encodeSet(seenVersions))
                    .apply()
                return 0
            }

            val fresh = rooms.filter { room ->
                room.messageCount > 0 &&
                    roomKey(room) !in seenVersions &&
                    !room.lastMessagePreview.isNullOrBlank()
            }
            if (fresh.isNotEmpty()) {
                fresh.forEach { seenVersions.add(roomKey(it)) }
                trimSet(seenVersions, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putString(KEY_SEEN_CHAT_VERSIONS, encodeSet(seenVersions))
                    .apply()
            }
            fresh.filter { room ->
                val sender = room.lastMessageSender?.trim().orEmpty()
                sender.isNotBlank() && !sender.equals(displayName.trim(), ignoreCase = true)
            }
        }

        if (updatedRooms.isEmpty() || !areNotificationsEnabled()) return 0

        var posted = 0
        updatedRooms.take(MAX_BATCH_POST).forEach { room ->
            val alreadyOpenInForeground = ActiveScreenTracker.isAppInForeground &&
                ActiveScreenTracker.activeChatRoomId == room.id
            if (!alreadyOpenInForeground) {
                val sender = room.lastMessageSender.orEmpty()
                val preview = room.lastMessagePreview.orEmpty()
                postNotification(
                    PushNotificationPayload(
                        messageId = "chat_${room.id}_${room.messageCount}",
                        notificationId = "chat_${room.id}_${room.messageCount}",
                        eventType = "CHAT_MESSAGE",
                        title = room.title,
                        message = "$sender: $preview",
                        referenceId = room.id
                    )
                )
                posted++
            }
        }
        return posted
    }

    /**
     * Exibe notificação push recebida pelo FirebaseMessagingService com deduplicação persistida.
     */
    fun postPushNotification(payload: PushNotificationPayload): Boolean {
        val dedupeKey = payload.notificationId?.takeIf { it.isNotBlank() } ?: payload.messageId
        val alreadyDelivered = synchronized(dedupeLock) {
            val delivered = readSetLocked(KEY_DELIVERED_IDS)
            if (dedupeKey in delivered) {
                true
            } else {
                delivered.add(dedupeKey)
                trimSet(delivered, MAX_DELIVERED_IDS, TRIM_DELIVERED_TO)
                prefs.edit()
                    .putString(KEY_DELIVERED_IDS, encodeSet(delivered))
                    .apply()
                false
            }
        }
        if (alreadyDelivered || !areNotificationsEnabled()) return false
        postNotification(payload)
        return true
    }

    /**
     * Envia um alerta de teste imediato para confirmar visual, som e permissão no aparelho.
     */
    fun sendTestNotification(): Boolean {
        if (!areNotificationsEnabled()) return false
        postNotification(
            PushNotificationPayload(
                messageId = "test_${System.currentTimeMillis()}",
                notificationId = null,
                eventType = "ADMIN_ANNOUNCEMENT",
                title = "Teste de alerta — HELP DESK 4º DSup",
                message = "As notificações estão funcionando corretamente neste aparelho.",
                referenceId = null,
                channelIdOverride = NotificationChannelType.TICKETS.channelId
            )
        )
        return true
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        NotificationChannelType.entries.forEach { type ->
            val channel = NotificationChannel(
                type.channelId,
                type.channelName,
                type.importance
            ).apply {
                description = type.description
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 220, 120, 220)
                enableLights(true)
                setShowBadge(true)
                setSound(soundUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postNotification(payload: PushNotificationPayload) {
        ensureChannels()
        val channelType = NotificationClassifier.channelByIdOrEvent(payload.channelIdOverride, payload.eventType)
        val isHigh = NotificationClassifier.isHighPriority(payload.eventType)
        val priority = if (isHigh) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        val category = if (payload.eventType.trim().uppercase() in setOf("CHAT_MESSAGE", "TICKET_COMMENT", "TICKET_USER_REPLY")) {
            NotificationCompat.CATEGORY_MESSAGE
        } else {
            NotificationCompat.CATEGORY_STATUS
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
        val accentColor = ContextCompat.getColor(context, R.color.notification_accent)

        // Versão pública discreta para tela bloqueada (sem dados sensíveis ou internos)
        val publicNotification = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_stat_helpdesk)
            .setColor(accentColor)
            .setContentTitle("HELP DESK — 4º DSup")
            .setContentText("Nova atualização disponível no aplicativo.")
            .setAutoCancel(true)
            .build()

        val builder = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_stat_helpdesk)
            .setColor(accentColor)
            .setContentTitle(safeTitle)
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setPriority(priority)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setCategory(category)

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode, builder.build())
        }
    }

    private fun ensureActiveUserLocked(userId: String) {
        val persistedUser = prefs.getString(KEY_ACTIVE_USER_ID, null)
        if (persistedUser != userId) {
            prefs.edit()
                .clear()
                .putString(KEY_ACTIVE_USER_ID, userId)
                .apply()
        }
        inMemoryUserId = userId
    }

    private fun readSetLocked(key: String): LinkedHashSet<String> {
        val raw = prefs.getString(key, "").orEmpty()
        val result = linkedSetOf<String>()
        if (raw.isNotBlank()) {
            raw.split(ENTRY_SEPARATOR).forEach { token ->
                if (token.isNotBlank()) result.add(token)
            }
        }
        return result
    }

    private fun encodeSet(items: LinkedHashSet<String>): String =
        items.joinToString(ENTRY_SEPARATOR)

    private fun trimSet(items: LinkedHashSet<String>, maxSize: Int, trimTo: Int) {
        while (items.size > maxSize && items.size > trimTo) {
            val first = items.firstOrNull() ?: break
            items.remove(first)
        }
    }

    companion object {
        const val EXTRA_EVENT_TYPE = "extra_notification_event_type"
        const val EXTRA_REFERENCE_ID = "extra_notification_reference_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        private const val PREFS_NAME = "helpdesk_notification_state"
        private const val KEY_ACTIVE_USER_ID = "active_user_id"
        private const val KEY_NOTIFS_SEEDED = "notifs_seeded"
        private const val KEY_DELIVERED_IDS = "delivered_ids"
        private const val KEY_TICKETS_SEEDED = "tickets_seeded"
        private const val KEY_SEEN_TICKET_IDS = "seen_ticket_ids"
        private const val KEY_CHATS_SEEDED = "chats_seeded"
        private const val KEY_SEEN_CHAT_VERSIONS = "seen_chat_versions"
        private const val ENTRY_SEPARATOR = "\n"
        private const val MAX_DELIVERED_IDS = 500
        private const val TRIM_DELIVERED_TO = 300
        private const val MAX_BATCH_POST = 4

        private val dedupeLock = Any()

        @Volatile
        private var inMemoryUserId: String? = null
    }
}
