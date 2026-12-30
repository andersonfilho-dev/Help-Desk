package com.example

import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationChannelType
import com.example.core.notifications.NotificationClassifier
import com.example.core.notifications.NotificationDestination
import com.example.domain.model.AccountStatus
import com.example.domain.model.AppNotification
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsAndUserDeleteUnitTest {

    private fun profile(id: String, role: UserRole, status: AccountStatus = AccountStatus.APROVADO) = UserProfile(
        id = id,
        fullName = "Usuário $id",
        email = "$id@4dsup.eb.mil.br",
        sector = "STI",
        role = role,
        status = status,
        createdAt = "2026-01-01T00:00:00Z",
        updatedAt = "2026-01-01T00:00:00Z"
    )

    @Test
    fun `notification classifier routes admin and ticket events properly`() {
        val regNotif = AppNotification(
            id = "n1",
            userId = "u1",
            title = "Novo cadastro",
            message = "Aguardando aprovação",
            eventType = "NEW_REGISTRATION",
            referenceId = "user-99",
            isRead = false,
            createdAt = "2026-01-01T12:00:00Z"
        )
        assertEquals(NotificationCategory.ADMIN, NotificationClassifier.categoryOf(regNotif.eventType))
        assertEquals(NotificationChannelType.ACCOUNT_SECURITY, NotificationClassifier.channelFor(regNotif.eventType))
        assertEquals(NotificationDestination.AdminPanel, NotificationClassifier.destinationFor(regNotif))
        assertTrue(NotificationClassifier.isHighPriority(regNotif.eventType))

        val ticketNotif = AppNotification(
            id = "n2",
            userId = "u2",
            title = "Chamado atualizado",
            message = "Resolvido",
            eventType = "TICKET_STATUS_CHANGED",
            referenceId = "ticket-42",
            isRead = false,
            createdAt = "2026-01-01T12:05:00Z"
        )
        assertEquals(NotificationCategory.TICKETS, NotificationClassifier.categoryOf(ticketNotif.eventType))
        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor(ticketNotif.eventType))
        assertEquals(NotificationDestination.TicketDetail("ticket-42"), NotificationClassifier.destinationFor(ticketNotif))

        val broadcastNotif = AppNotification(
            id = "n3",
            userId = "u2",
            title = "Manutenção programada",
            message = "Servidor reiniciará às 18h",
            eventType = "ADMIN_ANNOUNCEMENT",
            referenceId = "admin-1",
            isRead = false,
            createdAt = "2026-01-01T12:10:00Z"
        )
        assertEquals(NotificationCategory.ACCOUNT, NotificationClassifier.categoryOf(broadcastNotif.eventType))
        assertEquals(NotificationChannelType.ANNOUNCEMENTS, NotificationClassifier.channelFor(broadcastNotif.eventType))
        assertEquals(NotificationDestination.NotificationsCenter, NotificationClassifier.destinationFor(broadcastNotif))
        assertTrue(NotificationClassifier.isHighPriority(broadcastNotif.eventType))
    }

    @Test
    fun `rbac delete user enforces hierarchy and blocks self deletion`() {
        val superAdmin = profile("sa1", UserRole.SUPERADMIN)
        val otherSuperAdmin = profile("sa2", UserRole.SUPERADMIN)
        val admin = profile("adm1", UserRole.ADMINISTRADOR)
        val otherAdmin = profile("adm2", UserRole.ADMINISTRADOR)
        val tech = profile("tec1", UserRole.TECNICO)
        val user = profile("usr1", UserRole.USUARIO, AccountStatus.PENDENTE)
        val suspendedAdmin = profile("adm3", UserRole.ADMINISTRADOR, AccountStatus.SUSPENSO)

        assertFalse(RbacPolicy.canDeleteUser(superAdmin, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(superAdmin, otherSuperAdmin))
        assertTrue(RbacPolicy.canDeleteUser(superAdmin, admin))
        assertTrue(RbacPolicy.canDeleteUser(superAdmin, tech))
        assertTrue(RbacPolicy.canDeleteUser(superAdmin, user))

        assertFalse(RbacPolicy.canDeleteUser(admin, admin))
        assertFalse(RbacPolicy.canDeleteUser(admin, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(admin, otherAdmin))
        assertTrue(RbacPolicy.canDeleteUser(admin, tech))
        assertTrue(RbacPolicy.canDeleteUser(admin, user))

        assertFalse(RbacPolicy.canDeleteUser(tech, user))
        assertFalse(RbacPolicy.canDeleteUser(user, tech))
        assertFalse(RbacPolicy.canDeleteUser(suspendedAdmin, user))
    }

    @Test
    fun `only approved admins and superadmins can send broadcast notifications`() {
        assertTrue(RbacPolicy.canSendBroadcastNotification(profile("sa1", UserRole.SUPERADMIN)))
        assertTrue(RbacPolicy.canSendBroadcastNotification(profile("adm1", UserRole.ADMINISTRADOR)))
        assertFalse(RbacPolicy.canSendBroadcastNotification(profile("adm2", UserRole.ADMINISTRADOR, AccountStatus.PENDENTE)))
        assertFalse(RbacPolicy.canSendBroadcastNotification(profile("tec1", UserRole.TECNICO)))
        assertFalse(RbacPolicy.canSendBroadcastNotification(profile("usr1", UserRole.USUARIO)))
    }

    @Test
    fun `app update notification routes to update mode with high priority`() {
        val updateNotif = AppNotification(
            id = "n-upd",
            userId = "u1",
            title = "Nova atualização disponível (v1.2)",
            message = "Toque para baixar e instalar.",
            eventType = "APP_UPDATE",
            referenceId = "rel-1",
            isRead = false,
            createdAt = "2026-01-01T12:15:00Z"
        )
        assertEquals(NotificationDestination.AppUpdate, NotificationClassifier.destinationFor(updateNotif))
        assertEquals("Atualização", NotificationClassifier.badgeLabel(updateNotif.eventType))
        assertTrue(NotificationClassifier.isHighPriority(updateNotif.eventType))
    }

    @Test
    fun `app update policy validates version code and enforces https download urls`() {
        val newerHttps = AppRelease(
            id = "rel-2",
            versionCode = 2,
            versionName = "1.2",
            downloadUrl = "https://github.com/org/repo/releases/download/v1.2/helpdesk.apk",
            releaseNotes = "Melhorias",
            isMandatory = false,
            sha256Checksum = null,
            publishedAt = "2026-01-01T12:00:00Z"
        )
        val sameVersion = newerHttps.copy(versionCode = 1)
        val insecureHttp = newerHttps.copy(downloadUrl = "http://example.com/app.apk")
        val draftRelease = newerHttps.copy(versionCode = 4, isPublished = false)

        assertTrue(AppUpdatePolicy.isUpdateAvailable(currentVersionCode = 1, latest = newerHttps))
        assertFalse(AppUpdatePolicy.isUpdateAvailable(currentVersionCode = 1, latest = sameVersion))
        assertFalse(AppUpdatePolicy.isUpdateAvailable(currentVersionCode = 1, latest = insecureHttp))
        assertFalse(AppUpdatePolicy.isUpdateAvailable(currentVersionCode = 1, latest = draftRelease))
        assertFalse(AppUpdatePolicy.isUpdateAvailable(currentVersionCode = 1, latest = null))
        assertTrue(AppUpdatePolicy.isAdminCandidateAvailable(currentVersionCode = 1, latestPublished = newerHttps, pendingDraft = draftRelease))
        assertTrue(AppUpdatePolicy.isAdminCandidateAvailable(currentVersionCode = 3, latestPublished = newerHttps, pendingDraft = null))
        assertFalse(AppUpdatePolicy.isAdminCandidateAvailable(currentVersionCode = 2, latestPublished = newerHttps, pendingDraft = null))
        assertTrue(AppUpdatePolicy.isSafeDownloadUrl("https://github.com/org/repo/releases/download/v1.2/app.apk"))
        assertFalse(AppUpdatePolicy.isSafeDownloadUrl("http://github.com/org/repo/releases/download/v1.2/app.apk"))
        assertFalse(AppUpdatePolicy.isSafeDownloadUrl("file:///sdcard/app.apk"))
    }

    @Test
    fun `chat message notification routes directly to chat room with high priority`() {
        val chatNotif = AppNotification(
            id = "n-chat",
            userId = "u1",
            title = "Nova mensagem no Plantão STI",
            message = "Sgt Silva: Já estamos verificando o ponto de rede.",
            eventType = "CHAT_MESSAGE",
            referenceId = "room-abc-123",
            isRead = false,
            createdAt = "2026-01-01T12:20:00Z"
        )
        assertEquals(NotificationCategory.TICKETS, NotificationClassifier.categoryOf(chatNotif.eventType))
        assertEquals(NotificationChannelType.SUPPORT, NotificationClassifier.channelFor(chatNotif.eventType))
        assertEquals(NotificationDestination.ChatRoom("room-abc-123"), NotificationClassifier.destinationFor(chatNotif))
        assertEquals("Chat STI", NotificationClassifier.badgeLabel(chatNotif.eventType))
        assertTrue(NotificationClassifier.isHighPriority(chatNotif.eventType))
    }
}
