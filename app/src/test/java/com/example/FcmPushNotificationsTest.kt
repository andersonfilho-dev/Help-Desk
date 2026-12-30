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
            "helpdesk_support",
            "helpdesk_announcements",
            "helpdesk_security"
        )
        expectedIds.forEach { channelId ->
            val channel = sysManager!!.getNotificationChannel(channelId)
            assertNotNull("Canal obrigatório ausente: $channelId", channel)
            assertEquals(NotificationCompat.VISIBILITY_PRIVATE, channel.lockscreenVisibility)
        }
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
