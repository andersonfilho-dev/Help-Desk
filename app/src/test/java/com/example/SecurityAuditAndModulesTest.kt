package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.export.ReportExporter
import com.example.core.notifications.LocalNotificationManager
import com.example.core.notifications.NotificationClassifier
import com.example.core.notifications.NotificationDestination
import com.example.core.notifications.PushNotificationPayload
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.core.security.SessionCipher
import com.example.domain.model.AccountStatus
import com.example.domain.model.DashboardMetrics
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.presentation.tickets.TicketWizardValidator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAuditAndModulesTest {

    private lateinit var context: Context

    private val superAdmin = UserProfile(
        id = "super-1",
        fullName = "Tenente-Coronel Comandante",
        email = "superadmin@4dsup.eb.mil.br",
        sector = "Comando",
        role = UserRole.SUPERADMIN,
        status = AccountStatus.APROVADO,
        bond = EmploymentBond.MILITAR,
        rank = MilitaryRank.TC,
        warName = "Cmdt"
    )

    private val adminA = UserProfile(
        id = "admin-1",
        fullName = "Capitão Admin A",
        email = "admin.a@4dsup.eb.mil.br",
        sector = "STI",
        role = UserRole.ADMINISTRADOR,
        status = AccountStatus.APROVADO,
        bond = EmploymentBond.MILITAR,
        rank = MilitaryRank.CAP,
        warName = "AdminA"
    )

    private val adminB = adminA.copy(
        id = "admin-2",
        fullName = "Capitão Admin B",
        email = "admin.b@4dsup.eb.mil.br",
        warName = "AdminB"
    )

    private val technician = UserProfile(
        id = "tech-1",
        fullName = "3º Sgt Técnico",
        email = "tecnico@4dsup.eb.mil.br",
        sector = "STI",
        role = UserRole.TECNICO,
        status = AccountStatus.APROVADO,
        bond = EmploymentBond.MILITAR,
        rank = MilitaryRank.SGT_3,
        warName = "Tecnico"
    )

    private val regularUserA = UserProfile(
        id = "user-a",
        fullName = "Cabo Solicitante A",
        email = "user.a@4dsup.eb.mil.br",
        sector = "S1",
        role = UserRole.USUARIO,
        status = AccountStatus.APROVADO,
        bond = EmploymentBond.MILITAR,
        rank = MilitaryRank.CB,
        warName = "SolicitanteA"
    )

    private val regularUserB = regularUserA.copy(
        id = "user-b",
        email = "user.b@4dsup.eb.mil.br",
        warName = "SolicitanteB"
    )

    private val consultaUser = regularUserA.copy(
        id = "consulta-1",
        role = UserRole.CONSULTA,
        email = "consulta@4dsup.eb.mil.br",
        warName = "Consulta"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        LocalNotificationManager(context).resetSession()
    }

    private fun testCipher(): SessionCipher = object : SessionCipher {
        override fun encrypt(plainText: String): String = "enc:$plainText"
        override fun decrypt(encoded: String): String? =
            if (encoded.startsWith("enc:")) encoded.removePrefix("enc:") else null
    }

    @Test
    fun adminCannotManageSuperadminPeerAdminOrSelf() {
        assertTrue(RbacPolicy.canManageUser(adminA, regularUserA))
        assertTrue(RbacPolicy.canManageUser(adminA, technician))
        assertTrue(RbacPolicy.canManageUser(adminA, consultaUser))
        assertTrue(RbacPolicy.canDeleteUser(adminA, regularUserA))
        assertTrue(RbacPolicy.canManageUserRank(adminA, regularUserA))

        assertFalse(RbacPolicy.canManageUser(adminA, adminA))
        assertFalse(RbacPolicy.canManageUser(adminA, adminB))
        assertFalse(RbacPolicy.canManageUser(adminA, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(adminA, adminB))
        assertFalse(RbacPolicy.canDeleteUser(adminA, superAdmin))
        assertFalse(RbacPolicy.canManageUserRank(adminA, adminB))
        assertFalse(RbacPolicy.canManageUserRank(adminA, superAdmin))

        assertTrue(RbacPolicy.canManageUser(superAdmin, adminA))
        assertTrue(RbacPolicy.canDeleteUser(superAdmin, adminA))
        assertTrue(RbacPolicy.canManageUserRank(superAdmin, adminA))
        assertFalse(RbacPolicy.canManageUser(superAdmin, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(superAdmin, superAdmin.copy(id = "super-2")))

        assertFalse(RbacPolicy.canManageUser(technician, regularUserA))
        assertFalse(RbacPolicy.canManageUser(regularUserA, regularUserB))
        assertFalse(RbacPolicy.canManageUser(consultaUser, regularUserA))
    }

    @Test
    fun ticketVisibilityAndEditRulesProtectOwnershipAndClosedStates() {
        val openTicketA = Ticket(
            id = "t-1",
            protocol = "STI-2026-A1B2C3",
            requesterId = regularUserA.id,
            requesterName = regularUserA.displayName,
            requesterRank = regularUserA.rank,
            sector = "S1",
            location = "S1 — Sala 2",
            title = "Monitor sem sinal",
            description = "Cabo HDMI não dá vídeo na estação 02.",
            category = TicketCategory.HARDWARE,
            priority = TicketPriority.MEDIA,
            status = TicketStatus.ABERTO,
            openedAt = "2026-12-16T08:00:00Z"
        )
        val inProgressTicketA = openTicketA.copy(status = TicketStatus.EM_ANDAMENTO)
        val resolvedTicketA = openTicketA.copy(status = TicketStatus.RESOLVIDO)

        assertTrue(RbacPolicy.canViewTicket(regularUserA, openTicketA))
        assertTrue(RbacPolicy.canEditOwnTicket(regularUserA, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserA, inProgressTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserA, resolvedTicketA))

        assertFalse(RbacPolicy.canViewTicket(regularUserB, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserB, openTicketA))

        assertTrue(RbacPolicy.canViewTicket(consultaUser, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(consultaUser, openTicketA))
        assertFalse(RbacPolicy.canCommentOnTicket(consultaUser))

        assertTrue(RbacPolicy.canViewTicket(technician, openTicketA))
        assertTrue(RbacPolicy.canEditOwnTicket(technician, inProgressTicketA))
        assertTrue(RbacPolicy.canAttendTickets(technician))
    }

    @Test
    fun clientProtocolGenerationAvoidsCollisionsAcrossRapidCalls() {
        val generated = (1..200).map { TicketWizardValidator.generateClientProtocol() }.toSet()
        assertEquals(200, generated.size)
        generated.forEach { proto ->
            assertTrue("Formato inesperado: $proto", proto.matches(Regex("^STI-\\d{4}-[A-F0-9]{6}$")))
        }
    }

    @Test
    fun deviceIdentifierGeneratesPrivacySafeInstallationUuid() = runBlocking {
        val store = SecureSessionStore(context, sessionCipher = testCipher())
        val deviceProvider = DeviceIdentifierProvider(store)
        val meta1 = deviceProvider.collectMetadata()
        val meta2 = deviceProvider.collectMetadata()

        assertTrue(meta1.installationUuid.length >= 32)
        assertEquals(meta1.installationUuid, meta2.installationUuid)
        assertNotEquals("", meta1.appVersion)
    }

    @Test
    fun pushDeduplicationBlocksDuplicateNotificationIds() {
        val manager = LocalNotificationManager(context)
        val payload = PushNotificationPayload(
            messageId = "msg-1",
            notificationId = "notif-dup-100",
            eventType = "TICKET_RESOLVED",
            title = "Chamado resolvido",
            message = "Seu chamado STI-2026-0042 foi resolvido pela STI.",
            referenceId = "ticket-owned"
        )
        val deepLink = NotificationClassifier.parseDeepLinkFromMap(
            mapOf(
                "event_type" to payload.eventType,
                "reference_id" to payload.referenceId,
                "notification_id" to payload.notificationId
            )
        )
        assertNotNull(deepLink)
        assertEquals(NotificationDestination.TicketDetail("ticket-owned"), deepLink!!.destination)
        manager.postPushNotification(payload)
        assertFalse(manager.postPushNotification(payload))
    }

    @Test
    fun reportExporterNeutralizesCsvFormulasAndHandlesEmptyDatasetsSafely() {
        val exporter = ReportExporter(context)
        val maliciousTicket = Ticket(
            id = "t-csv-1",
            protocol = "STI-2026-0100",
            requesterId = regularUserA.id,
            requesterName = "@attacker",
            requesterRank = MilitaryRank.CB,
            sector = "S1",
            location = "Sala 1",
            title = "=CMD|' /C calc'!A0",
            description = "Teste CSV",
            category = TicketCategory.SOFTWARE,
            priority = TicketPriority.BAIXA,
            status = TicketStatus.ABERTO,
            openedAt = "2026-12-16T08:00:00Z"
        )
        val csvUri = exporter.exportTicketsCsv(listOf(maliciousTicket))
        assertNotNull(csvUri)
        val csvDir = File(context.cacheDir, "reports")
        val csvFile = csvDir.listFiles()?.filter { it.extension == "csv" }?.maxByOrNull { it.lastModified() }
        assertNotNull(csvFile)
        val csvText = csvFile!!.readText()
        assertTrue("Fórmula '=' deve ser neutralizada com apóstrofo", csvText.contains("\"'=CMD"))
        assertTrue("Fórmula '@' deve ser neutralizada com apóstrofo", csvText.contains("\"'@attacker\""))

        val emptyCsvUri = exporter.exportTicketsCsv(emptyList())
        assertNotNull(emptyCsvUri)
        val summaryLines = exporter.buildSummaryLines(DashboardMetrics())
        assertEquals(4, summaryLines.size)
        assertTrue(summaryLines.first().contains("Total de Chamados: 0"))
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.exists() }
    }

    @Test
    fun firestoreRulesEnforceDefaultDenyZeroTrustRbacAndEmailVerification() {
        val rules = resolveRepoFile("firestore.rules").readText()

        assertTrue(rules.contains("allow read, write: if false;"))
        assertTrue(rules.contains("request.auth.token.email_verified == true"))
        assertTrue(rules.contains("isBootstrapSuperAdmin()"))
        assertTrue(rules.contains("isMigratedOwner(emailHash)"))
        assertTrue(rules.contains("sizeBytes <= 600000"))
        assertTrue(rules.contains("isValidBoundedUidList"))
        assertFalse(rules.contains("allow read, write: if true;"))
    }

    @Test
    fun androidSourceContainsNoSecretsAnonymousAuthOrDefaultFirestoreInstance() {
        val mainSrcDir = resolveRepoFile("app/src/main")
        val sourceFiles = mainSrcDir.walkTopDown().filter {
            it.isFile && (it.extension == "kt" || it.extension == "xml" || it.extension == "json")
        }
        sourceFiles.forEach { file ->
            val content = file.readText()
            assertFalse("Chave privada Firebase proibida em ${file.name}", content.contains("BEGIN PRIVATE KEY"))
            assertFalse("Chave service_role proibida em ${file.name}", content.contains("SUPABASE_SERVICE_ROLE_KEY"))
            assertFalse("signInAnonymously proibido em ${file.name}", content.contains("signInAnonymously("))
            assertFalse("signInWithEmailAndPassword proibido em ${file.name}", content.contains("signInWithEmailAndPassword("))
            assertFalse("Instância default do Firestore proibida em ${file.name}", content.contains("FirebaseFirestore.getInstance()"))
            assertFalse("Instância default Firebase.firestore proibida em ${file.name}", content.contains("Firebase.firestore"))
        }
    }
}
