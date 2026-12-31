package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.core.notifications.LocalNotificationManager
import com.example.core.notifications.NotificationChannelType
import com.example.core.notifications.NotificationClassifier
import com.example.core.notifications.NotificationDestination
import com.example.core.notifications.PendingDeepLinkHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FcmPushNotificationsTest {

    @Test
    fun allFourOfficialNotificationChannelsAreCreatedWithPrivateLockscreenVisibility() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = LocalNotificationManager(context)
        manager.ensureChannels()

        val sysManager = context.getSystemService(NotificationManager::class.java)
        assertNotNull(sysManager)

        val expectedIds = listOf(
            "helpdesk_tickets",
            "helpdesk_support_v2",
            "helpdesk_announcements",
            "helpdesk_security"
        )
        expectedIds.forEach { channelId ->
            val channel = sysManager!!.getNotificationChannel(channelId)
            assertNotNull("Canal obrigatório ausente: $channelId", channel)
            assertEquals(NotificationCompat.VISIBILITY_PRIVATE, channel.lockscreenVisibility)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        }
        assertEquals(
            NotificationChannelType.SUPPORT,
            NotificationClassifier.channelByIdOrEvent("helpdesk_support", "TICKET_COMMENT")
        )
    }

    @Test
    fun notificationClassifierMapsEventsToTheFourOfficialChannels() {
        assertEquals(NotificationChannelType.TICKETS, NotificationClassifier.channelFor("TICKET_CREATED"))
        assertEquals(NotificationChannelType.TICKETS, NotificationClassifier.channelFor("TICKET_ASSIGNED"))
        assertEquals(NotificationChannelType.TICKETS, NotificationClassifier.channelFor("TICKET_RESOLVED"))
        assertEquals(NotificationChannelType.TICKETS, NotificationClassifier.channelFor("TICKET_CLOSED"))

        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor("TICKET_STATUS_CHANGED"))
        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor("TICKET_WAITING_USER"))
        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor("TICKET_COMMENT"))
        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor("CHAT_MESSAGE"))

        assertEquals(NotificationChannelType.ANNOUNCEMENTS, NotificationClassifier.channelFor("ADMIN_ANNOUNCEMENT"))
        assertEquals(NotificationChannelType.ANNOUNCEMENTS, NotificationClassifier.channelFor("APP_UPDATE"))

        assertEquals(NotificationChannelType.ACCOUNT_SECURITY, NotificationClassifier.channelFor("NEW_REGISTRATION"))
        assertEquals(NotificationChannelType.ACCOUNT_SECURITY, NotificationClassifier.channelFor("ACCOUNT_APPROVED"))
        assertEquals(NotificationChannelType.ACCOUNT_SECURITY, NotificationClassifier.channelFor("ACCOUNT_REJECTED"))
        assertEquals(NotificationChannelType.ACCOUNT_SECURITY, NotificationClassifier.channelFor("DEVICE_REVOKED"))
    }

    @Test
    fun deepLinkParserHandlesFcmBackgroundBundleAndPreservesPendingIntentAcrossLogin() {
        val fcmExtras = Bundle().apply {
            putString("event_type", "TICKET_ASSIGNED")
            putString("reference_id", "ticket-000124")
            putString("notification_id", "notif-99")
        }

        val parsed = NotificationClassifier.parseDeepLinkFromBundle(fcmExtras)
        assertNotNull(parsed)
        assertEquals("TICKET_ASSIGNED", parsed!!.eventType)
        assertEquals("notif-99", parsed.notificationId)
        assertEquals(NotificationDestination.TicketDetail("ticket-000124"), parsed.destination)

        PendingDeepLinkHolder.set(parsed)
        assertEquals(parsed, PendingDeepLinkHolder.pending.value)

        val consumed = PendingDeepLinkHolder.consume()
        assertEquals(parsed, consumed)
        assertNull(PendingDeepLinkHolder.pending.value)
    }

    @Test
    fun persistedDeduplicationFiresNewUnreadAlertsAfterProcessRestartWithoutReFiringOldOnes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val firstInstance = LocalNotificationManager(context)
        firstInstance.resetSession()

        val initial = listOf(
            com.example.domain.model.AppNotification(
                id = "n1",
                userId = "u1",
                title = "Antigo",
                message = "Alerta antigo",
                eventType = "TICKET_CREATED",
                isRead = false,
                createdAt = "2026-01-01T10:00:00Z"
            )
        )
        // Primeiro seed apenas registra histórico existente
        assertEquals(0, firstInstance.syncAndNotify("u1", initial))

        // Nova instância simulando HelpDeskSyncWorker após o Android encerrar o processo
        val workerInstance = LocalNotificationManager(context)
        val afterBackground = initial + com.example.domain.model.AppNotification(
            id = "n2",
            userId = "u1",
            title = "Novo chamado",
            message = "Aberto com o app fechado",
            eventType = "TICKET_CREATED",
            isRead = false,
            createdAt = "2026-01-01T10:05:00Z"
        )
        // Em Robolectric API 36 sem grant explícito de POST_NOTIFICATIONS, areNotificationsEnabled()
        // pode retornar false; garantimos que com ShadowNotificationManager/permissão concedida ele posta 1.
        val app = context as android.app.Application
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val sysManager = context.getSystemService(NotificationManager::class.java)
        org.robolectric.Shadows.shadowOf(sysManager).setNotificationsEnabled(true)

        assertEquals(1, workerInstance.syncAndNotify("u1", afterBackground))
        // Repetição da mesma lista não duplica
        assertEquals(0, workerInstance.syncAndNotify("u1", afterBackground))
    }

    @Test
    fun staffReceivesNewTicketAndChatAlertsAfterRestartWhileIgnoringOwnMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as android.app.Application
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val sysManager = context.getSystemService(NotificationManager::class.java)
        org.robolectric.Shadows.shadowOf(sysManager).setNotificationsEnabled(true)

        val firstInstance = LocalNotificationManager(context)
        firstInstance.resetSession()

        val oldTicket = com.example.domain.model.Ticket(
            id = "t1",
            protocol = "4DSUP-2026-0001",
            requesterId = "user-a",
            requesterName = "Sd Silva",
            sector = "STI",
            location = "Sala 1",
            title = "PC antigo",
            description = "Desc",
            category = com.example.domain.model.TicketCategory.HARDWARE,
            priority = com.example.domain.model.TicketPriority.MEDIA,
            status = com.example.domain.model.TicketStatus.ABERTO,
            openedAt = "2026-01-01T10:00:00Z"
        )
        val newTicket = oldTicket.copy(
            id = "t2",
            protocol = "4DSUP-2026-0002",
            requesterId = "user-b",
            requesterName = "Cap Souza",
            title = "Sem rede"
        )
        assertEquals(0, firstInstance.syncTicketsAndNotify("tech-1", true, listOf(oldTicket)))

        val workerInstance = LocalNotificationManager(context)
        assertEquals(1, workerInstance.syncTicketsAndNotify("tech-1", true, listOf(oldTicket, newTicket)))
        assertEquals(0, workerInstance.syncTicketsAndNotify("tech-1", true, listOf(oldTicket, newTicket)))

        val roomBase = com.example.domain.model.ChatRoom(
            id = "r1",
            channelType = com.example.domain.model.ChatChannelType.SUPPORT_DESK,
            title = "Suporte",
            createdBy = "user-b",
            createdByName = "Cap Souza",
            status = com.example.domain.model.ChatRoomStatus.OPEN,
            messageCount = 1,
            lastMessageSender = "Cap Souza",
            lastMessagePreview = "Oi"
        )
        assertEquals(0, firstInstance.syncChatRoomsAndNotify("tech-1", "Sgt Tech", listOf(roomBase)))
        // Mensagem própria não dispara alerta
        assertEquals(
            0,
            workerInstance.syncChatRoomsAndNotify(
                "tech-1",
                "Sgt Tech",
                listOf(roomBase.copy(messageCount = 2, lastMessageSender = "Sgt Tech", lastMessagePreview = "Vou verificar"))
            )
        )
        // Mensagem de outro usuário dispara alerta
        assertEquals(
            1,
            workerInstance.syncChatRoomsAndNotify(
                "tech-1",
                "Sgt Tech",
                listOf(roomBase.copy(messageCount = 3, lastMessageSender = "Cap Souza", lastMessagePreview = "Obrigado!"))
            )
        )
    }

    @Test
    fun sanitizePushBodyRedactsSensitiveCredentialsAndTokens() {
        val raw = "Acesso atualizado token=abc123456 e senha: Segredo99!"
        val sanitized = NotificationClassifier.sanitizePushBody(raw)
        assertFalse(sanitized.contains("abc123456"))
        assertFalse(sanitized.contains("Segredo99!"))
        assertTrue(sanitized.contains("[oculto]"))
    }

    @Test
    fun googleServicesConfigMatchesPackageProjectAndNamedDatabaseWithoutPrivateKeys() {
        val candidates = listOf(File("google-services.json"), File("app/google-services.json"))
        val gsFile = candidates.firstOrNull { it.exists() }
        assertNotNull("app/google-services.json deve existir", gsFile)
        val content = gsFile!!.readText()
        assertTrue(content.contains("com.aistudio.helpdeskdsup.m4k9rz"))
        assertTrue(content.contains("gen-lang-client-0195824743"))
        assertFalse("Chave privada Firebase NUNCA pode estar no projeto Android", content.contains("BEGIN PRIVATE KEY"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertEquals("ai-studio-android-helpdesk-8ba38f09-5b3e-4cf1-bf64-fa20ea88ea6d", dbId)
    }
}
