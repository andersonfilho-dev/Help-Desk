package com.example.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.AppNotification

enum class NotificationCategory(val label: String) {
    ADMIN("Administração"),
    TICKETS("Chamados"),
    ACCOUNT("Conta e Avisos")
}

enum class NotificationChannelType(
    val channelId: String,
    val channelName: String,
    val description: String
) {
    ADMIN_ALERTS(
        channelId = "helpdesk_admin_alerts",
        channelName = "Alertas Administrativos e STI",
        description = "Novos cadastros pendentes, chamados abertos, respostas de usuários e notas técnicas."
    ),
    USER_UPDATES(
        channelId = "helpdesk_user_updates",
        channelName = "Atualizações de Chamados e Conta",
        description = "Aprovações de conta, andamento de chamados, respostas da STI e comunicados oficiais."
    )
}

sealed interface NotificationDestination {
    data object AdminPanel : NotificationDestination
    data class TicketDetail(val ticketId: String) : NotificationDestination
    data object AppUpdate : NotificationDestination
    data object None : NotificationDestination
}

/**
 * Classificação determinística de notificações (independente de Android, testável em JVM).
 */
object NotificationClassifier {

    fun categoryOf(eventType: String): NotificationCategory = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION", "TICKET_INTERNAL_NOTE", "TICKET_USER_REPLY" -> NotificationCategory.ADMIN
        "TICKET_CREATED", "TICKET_ASSIGNED", "TICKET_STATUS_CHANGED", "TICKET_COMMENT" -> NotificationCategory.TICKETS
        else -> NotificationCategory.ACCOUNT
    }

    fun channelFor(eventType: String): NotificationChannelType = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION", "TICKET_CREATED", "TICKET_USER_REPLY", "TICKET_INTERNAL_NOTE" ->
            NotificationChannelType.ADMIN_ALERTS
        else ->
            NotificationChannelType.USER_UPDATES
    }

    fun isHighPriority(eventType: String): Boolean = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION",
        "TICKET_CREATED",
        "TICKET_USER_REPLY",
        "ADMIN_ANNOUNCEMENT",
        "APP_UPDATE",
        "ACCOUNT_SUSPENDED",
        "DEVICE_REVOKED" -> true
        else -> false
    }

    fun badgeLabel(eventType: String): String = when (eventType.trim().uppercase()) {
        "NEW_REGISTRATION" -> "Cadastro"
        "TICKET_CREATED" -> "Novo Chamado"
        "TICKET_ASSIGNED" -> "Atribuição"
        "TICKET_STATUS_CHANGED" -> "Status"
        "TICKET_COMMENT" -> "Resposta STI"
        "TICKET_USER_REPLY" -> "Resposta"
        "TICKET_INTERNAL_NOTE" -> "Nota Interna"
        "ADMIN_ANNOUNCEMENT" -> "Comunicado STI"
        "APP_UPDATE" -> "Atualização"
        "ACCOUNT_APPROVED", "APPROVE", "REACTIVATE" -> "Aprovado"
        "ACCOUNT_REJECTED", "REJECT" -> "Rejeitado"
        "ACCOUNT_SUSPENDED", "SUSPEND" -> "Suspenso"
        "ROLE_CHANGED", "CHANGE_ROLE" -> "Perfil"
        "DEVICE_REVOKED", "REVOKE_DEVICE" -> "Segurança"
        else -> "Alerta"
    }

    fun destinationFor(notification: AppNotification): NotificationDestination {
        val type = notification.eventType.trim().uppercase()
        val ref = notification.referenceId?.trim().orEmpty()
        return when (type) {
            "NEW_REGISTRATION" -> NotificationDestination.AdminPanel
            "APP_UPDATE" -> NotificationDestination.AppUpdate
            "TICKET_CREATED",
            "TICKET_ASSIGNED",
            "TICKET_STATUS_CHANGED",
            "TICKET_COMMENT",
            "TICKET_USER_REPLY",
            "TICKET_INTERNAL_NOTE" -> {
                if (ref.isNotBlank()) NotificationDestination.TicketDetail(ref) else NotificationDestination.None
            }
            else -> NotificationDestination.None
        }
    }
}

/**
 * Gerencia canais de notificação do Android e dispara alertas locais discretos
 * para novas notificações recebidas via Supabase Realtime ou sincronização periódica.
 */
class LocalNotificationManager(private val context: Context) {

    private val deliveredIds = linkedSetOf<String>()
    private var seeded = false
    private var activeUserId: String? = null

    init {
        ensureChannels()
    }

    fun resetSession() {
        deliveredIds.clear()
        seeded = false
        activeUserId = null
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

        val freshUnread = notifications.filter { !it.isRead && it.id !in deliveredIds }
        if (freshUnread.isEmpty()) return

        freshUnread.forEach { deliveredIds.add(it.id) }
        if (deliveredIds.size > 500) {
            val overflow = deliveredIds.size - 300
            repeat(overflow) { deliveredIds.firstOrNull()?.let { deliveredIds.remove(it) } }
        }

        if (!hasSystemPermission()) return

        freshUnread.take(4).forEach { notif ->
            postNotification(notif)
        }
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val adminChannel = NotificationChannel(
            NotificationChannelType.ADMIN_ALERTS.channelId,
            NotificationChannelType.ADMIN_ALERTS.channelName,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = NotificationChannelType.ADMIN_ALERTS.description
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        val userChannel = NotificationChannel(
            NotificationChannelType.USER_UPDATES.channelId,
            NotificationChannelType.USER_UPDATES.channelName,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = NotificationChannelType.USER_UPDATES.description
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        // Canal para notificações FCM (push do Firebase)
        val fcmChannel = NotificationChannel(
            HelpDeskFirebaseMessagingService.CHANNEL_ID,
            "Notificações Push HELP DESK",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertas recebidos via Firebase Cloud Messaging quando o app está fechado."
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(adminChannel)
        manager.createNotificationChannel(userChannel)
        manager.createNotificationChannel(fcmChannel)
    }

    private fun postNotification(notification: AppNotification) {
        val channelType = NotificationClassifier.channelFor(notification.eventType)
        val priority = if (NotificationClassifier.isHighPriority(notification.eventType)) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EVENT_TYPE, notification.eventType)
            putExtra(EXTRA_REFERENCE_ID, notification.referenceId)
        }
        val requestCode = notification.id.hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Versão pública discreta para tela bloqueada (proteção de dados institucionais)
        val publicNotification = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("HELP DESK — 4º DSup")
            .setContentText("Nova atualização disponível no aplicativo.")
            .setAutoCancel(true)
            .build()

        val builder = NotificationCompat.Builder(context, channelType.channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(notification.title)
            .setContentText(notification.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.message))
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
    }
}
