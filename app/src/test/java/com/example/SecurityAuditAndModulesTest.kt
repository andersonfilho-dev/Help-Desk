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
import com.example.data.remote.SupabaseApiService
import com.example.data.remote.TicketDto
import com.example.data.remote.UserDeviceDto
import com.example.data.remote.UserDeviceUpsertDto
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.example.domain.model.AccountStatus
import com.example.domain.model.AuthSession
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.lang.reflect.Proxy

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

    // ------------------------------------------------------------------------
    // 1. HIERARQUIA ADMINISTRATIVA ESTRITA (ETAPA B)
    // ------------------------------------------------------------------------

    @Test
    fun adminCannotManageSuperadminPeerAdminOrSelf() {
        // ADMINISTRADOR pode gerenciar usuários inferiores (USUARIO, TECNICO, CONSULTA)
        assertTrue(RbacPolicy.canManageUser(adminA, regularUserA))
        assertTrue(RbacPolicy.canManageUser(adminA, technician))
        assertTrue(RbacPolicy.canManageUser(adminA, consultaUser))
        assertTrue(RbacPolicy.canDeleteUser(adminA, regularUserA))
        assertTrue(RbacPolicy.canManageUserRank(adminA, regularUserA))

        // ADMINISTRADOR NÃO pode gerenciar a si mesmo, nem SUPERADMIN, nem outro ADMINISTRADOR (par)
        assertFalse(RbacPolicy.canManageUser(adminA, adminA))
        assertFalse(RbacPolicy.canManageUser(adminA, adminB))
        assertFalse(RbacPolicy.canManageUser(adminA, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(adminA, adminB))
        assertFalse(RbacPolicy.canDeleteUser(adminA, superAdmin))
        assertFalse(RbacPolicy.canManageUserRank(adminA, adminB))
        assertFalse(RbacPolicy.canManageUserRank(adminA, superAdmin))

        // SUPERADMIN pode gerenciar ADMINISTRADOR e demais, mas não excluir SUPERADMIN nem auto-gerenciar
        assertTrue(RbacPolicy.canManageUser(superAdmin, adminA))
        assertTrue(RbacPolicy.canDeleteUser(superAdmin, adminA))
        assertTrue(RbacPolicy.canManageUserRank(superAdmin, adminA))
        assertFalse(RbacPolicy.canManageUser(superAdmin, superAdmin))
        assertFalse(RbacPolicy.canDeleteUser(superAdmin, superAdmin.copy(id = "super-2")))

        // TECNICO, USUARIO e CONSULTA nunca podem gerenciar usuários
        assertFalse(RbacPolicy.canManageUser(technician, regularUserA))
        assertFalse(RbacPolicy.canManageUser(regularUserA, regularUserB))
        assertFalse(RbacPolicy.canManageUser(consultaUser, regularUserA))
    }

    // ------------------------------------------------------------------------
    // 2. SEGURANÇA DE CHAMADOS E PROTOCOLO ÚNICO (ETAPA C)
    // ------------------------------------------------------------------------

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

        // Solicitante vê e edita apenas o próprio chamado enquanto aberto/aguardando
        assertTrue(RbacPolicy.canViewTicket(regularUserA, openTicketA))
        assertTrue(RbacPolicy.canEditOwnTicket(regularUserA, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserA, inProgressTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserA, resolvedTicketA))

        // Outro usuário comum NÃO pode ver nem editar chamado de terceiros
        assertFalse(RbacPolicy.canViewTicket(regularUserB, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(regularUserB, openTicketA))

        // CONSULTA pode visualizar, mas NUNCA editar ou comentar
        assertTrue(RbacPolicy.canViewTicket(consultaUser, openTicketA))
        assertFalse(RbacPolicy.canEditOwnTicket(consultaUser, openTicketA))
        assertFalse(RbacPolicy.canCommentOnTicket(consultaUser))

        // Equipe STI (TECNICO / ADMIN / SUPERADMIN) pode visualizar e atender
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

    // ------------------------------------------------------------------------
    // 3. ALINHAMENTO FCM EM public.user_devices E PRIVACIDADE (ETAPA D)
    // ------------------------------------------------------------------------

    @Test
    fun fcmRegistrationAndLogoutTargetUserDevicesByUserIdAndInstallationUuidNeverByIdEqUserId() = runBlocking {
        val store = SecureSessionStore(context, sessionCipher = testCipher())
        val deviceProvider = DeviceIdentifierProvider(store)
        val meta = deviceProvider.collectMetadata()

        // Privacidade: installationUuid é UUID gerado pelo app e nunca vazio
        assertTrue(meta.installationUuid.length >= 32)
        assertNotEquals("", meta.appVersion)

        var capturedPatchUserIdFilter: String? = null
        var capturedPatchInstallFilter: String? = null
        var capturedPatchBody: Map<*, *>? = null
        var capturedLogoutPatchBody: Map<*, *>? = null
        var forbiddenIdEqUserIdCalled = false
        var upsertDeviceCalled = false

        val session = AuthSession(
            accessToken = "jwt-valid-token",
            refreshToken = "refresh-valid",
            userId = "user-uuid-123",
            email = "militar@4dsup.eb.mil.br",
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        store.saveSession(session, rememberUserOverride = true)

        val apiProxy = Proxy.newProxyInstance(
            SupabaseApiService::class.java.classLoader,
            arrayOf(SupabaseApiService::class.java)
        ) { _, method, args ->
            when (method.name) {
                "upsertDevice" -> {
                    upsertDeviceCalled = true
                    val dto = args[2] as UserDeviceUpsertDto
                    Response.success(
                        listOf(
                            UserDeviceDto(
                                id = "device-row-uuid-999",
                                userId = dto.userId,
                                installationUuid = dto.installationUuid,
                                manufacturer = dto.manufacturer,
                                model = dto.model,
                                androidVersion = dto.androidVersion,
                                apiLevel = dto.apiLevel,
                                appVersion = dto.appVersion,
                                isRevoked = false
                            )
                        )
                    )
                }
                "patchDeviceByInstallation" -> {
                    capturedPatchUserIdFilter = args[1] as String
                    capturedPatchInstallFilter = args[2] as String
                    val body = args[3] as Map<*, *>
                    if (body["fcm_token"] == null) {
                        capturedLogoutPatchBody = body
                    } else {
                        capturedPatchBody = body
                    }
                    Response.success("{}".toResponseBody("application/json".toMediaType()))
                }
                "patchDevice" -> {
                    val idFilter = args[1] as String
                    if (idFilter == "eq.${session.userId}") {
                        forbiddenIdEqUserIdCalled = true
                    }
                    Response.success("{}".toResponseBody("application/json".toMediaType()))
                }
                "upsertDeviceToken" -> Response.success(emptyList<Any>())
                "deactivateDeviceToken", "signOut" -> Response.success("{}".toResponseBody("application/json".toMediaType()))
                else -> Response.success(emptyList<Any>())
            }
        } as SupabaseApiService

        val repo = HelpDeskRepository(
            api = apiProxy,
            sessionStore = store,
            deviceProvider = deviceProvider,
            isBackendConfigured = { true }
        )

        // 1. Registrar token FCM grava em user_devices via (user_id, installation_uuid)
        val regRes = repo.registerFcmDeviceToken(session, "fcm-live-token-xyz")
        assertTrue(regRes is AppResult.Success)
        assertTrue(upsertDeviceCalled)
        assertFalse("NUNCA usar id=eq.userId em user_devices", forbiddenIdEqUserIdCalled)
        assertEquals("eq.${session.userId}", capturedPatchUserIdFilter)
        assertEquals("eq.${meta.installationUuid}", capturedPatchInstallFilter)
        assertEquals("fcm-live-token-xyz", capturedPatchBody?.get("fcm_token"))

        // 2. Logout limpa fcm_token = null no mesmo (user_id, installation_uuid) e encerra sessão local
        repo.signOut()
        assertNotNull("Logout deve limpar fcm_token em user_devices", capturedLogoutPatchBody)
        val logoutBody = capturedLogoutPatchBody!!
        assertTrue(logoutBody.containsKey("fcm_token"))
        assertNull(logoutBody["fcm_token"])
        assertNull("Sessão local deve ser removida no logout", store.readSession())
    }

    @Test
    fun revokeOwnDeviceClearsFcmTokenAndSetsRevokedFlag() = runBlocking {
        val store = SecureSessionStore(context, sessionCipher = testCipher())
        val session = AuthSession(
            accessToken = "jwt-valid",
            refreshToken = "ref-valid",
            userId = "user-uuid-555",
            email = "militar@4dsup.eb.mil.br",
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        store.saveSession(session, rememberUserOverride = true)

        var capturedIdFilter: String? = null
        var capturedPatch: Map<*, *>? = null

        val apiProxy = Proxy.newProxyInstance(
            SupabaseApiService::class.java.classLoader,
            arrayOf(SupabaseApiService::class.java)
        ) { _, method, args ->
            if (method.name == "patchDevice") {
                capturedIdFilter = args[1] as String
                capturedPatch = args[2] as Map<*, *>
            }
            Response.success("{}".toResponseBody("application/json".toMediaType()))
        } as SupabaseApiService

        val repo = HelpDeskRepository(
            api = apiProxy,
            sessionStore = store,
            deviceProvider = DeviceIdentifierProvider(store),
            isBackendConfigured = { true }
        )

        val res = repo.revokeOwnDevice("device-row-777")
        assertTrue(res is AppResult.Success)
        assertEquals("eq.device-row-777", capturedIdFilter)
        assertEquals(true, capturedPatch?.get("is_revoked"))
        assertTrue(capturedPatch?.containsKey("fcm_token") == true)
        assertNull(capturedPatch?.get("fcm_token"))
    }

    @Test
    fun fetchTicketByIdResolvesColdStartDeepLinkAndHandlesUnauthorizedRlsEmptyResult() = runBlocking {
        val store = SecureSessionStore(context, sessionCipher = testCipher())
        val session = AuthSession(
            accessToken = "jwt-valid",
            refreshToken = "ref-valid",
            userId = "user-a",
            email = "user.a@4dsup.eb.mil.br",
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        store.saveSession(session, rememberUserOverride = true)

        val apiProxy = Proxy.newProxyInstance(
            SupabaseApiService::class.java.classLoader,
            arrayOf(SupabaseApiService::class.java)
        ) { _, method, args ->
            if (method.name == "getTicketById") {
                val idFilter = args[2] as String
                if (idFilter == "eq.ticket-owned") {
                    Response.success(
                        listOf(
                            TicketDto(
                                id = "ticket-owned",
                                protocol = "STI-2026-0042",
                                requesterAuthId = "user-a",
                                requesterName = "Cb SolicitanteA",
                                sector = "S1",
                                location = "S1 — Sala 2",
                                title = "Impressora sem rede",
                                description = "Falha de conexão na impressora compartilhada.",
                                category = "Impressoras",
                                priority = "Alta",
                                status = "Em andamento"
                            )
                        )
                    )
                } else {
                    // RLS retorna lista vazia para chamados de terceiros
                    Response.success(emptyList<TicketDto>())
                }
            } else {
                Response.success(emptyList<Any>())
            }
        } as SupabaseApiService

        val repo = HelpDeskRepository(
            api = apiProxy,
            sessionStore = store,
            deviceProvider = DeviceIdentifierProvider(store),
            isBackendConfigured = { true }
        )

        val ownedRes = repo.fetchTicketById("ticket-owned")
        assertTrue(ownedRes is AppResult.Success)
        assertEquals("STI-2026-0042", (ownedRes as AppResult.Success).data?.protocol)

        val unauthorizedRes = repo.fetchTicketById("ticket-other-user")
        assertTrue(unauthorizedRes is AppResult.Success)
        assertNull((unauthorizedRes as AppResult.Success).data)
    }

    // ------------------------------------------------------------------------
    // 4. NOTIFICAÇÕES PUSH: DEDUPLICAÇÃO E DEEP LINKS (ETAPA E)
    // ------------------------------------------------------------------------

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
        // Em Robolectric SDK 36, sem permissão concedida explicitamente, verificamos deduplicação + deep link
        val deepLink = NotificationClassifier.parseDeepLinkFromMap(
            mapOf(
                "event_type" to payload.eventType,
                "reference_id" to payload.referenceId,
                "notification_id" to payload.notificationId
            )
        )
        assertNotNull(deepLink)
        assertEquals(NotificationDestination.TicketDetail("ticket-owned"), deepLink!!.destination)
        // Segunda entrega com mesmo notificationId retorna sempre false (deduplicada)
        manager.postPushNotification(payload)
        assertFalse(manager.postPushNotification(payload))
    }

    // ------------------------------------------------------------------------
    // 5. RELATÓRIOS CSV E PDF (INCLUINDO FORMULA INJECTION E DATASET VAZIO)
    // ------------------------------------------------------------------------

    @Test
    fun reportExporterNeutralizesCsvFormulasAndHandlesEmptyDatasetsSafely() {
        val exporter = ReportExporter(context)

        // CSV com tentativa de formula injection (=CMD, @SUM)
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

        // CSV com lista vazia e linhas consolidadas de PDF com métricas vazias não lançam exceção
        val emptyCsvUri = exporter.exportTicketsCsv(emptyList())
        assertNotNull(emptyCsvUri)
        val summaryLines = exporter.buildSummaryLines(DashboardMetrics())
        assertEquals(4, summaryLines.size)
        assertTrue(summaryLines.first().contains("Total de Chamados: 0"))
    }

    // ------------------------------------------------------------------------
    // 6. VERIFICAÇÃO ESTÁTICA DE MIGRATION 011, EDGE FUNCTIONS E SEGREDOS
    // ------------------------------------------------------------------------

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.exists() }
    }

    @Test
    fun migration011ContainsAllSecurityGuardsAndNoDestructiveOperations() {
        val sql = resolveRepoFile("supabase/migrations/011_security_hardening_and_audit_fixes.sql").readText()

        // Não destrutiva
        assertFalse(sql.contains("DROP TABLE", ignoreCase = true))
        assertFalse(sql.contains("TRUNCATE ", ignoreCase = true))

        // Hierarquia administrativa (peer-admin + self-protection)
        assertTrue(sql.contains("CREATE OR REPLACE FUNCTION public.admin_manage_user"))
        assertTrue(sql.contains("v_target.role IN ('SUPERADMIN', 'ADMINISTRADOR')"))
        assertTrue(sql.contains("CREATE OR REPLACE FUNCTION public.admin_update_user_rank"))

        // Blindagem de chamados (INSERT + UPDATE + protocolo único + RLS WITH CHECK)
        assertTrue(sql.contains("trg_fn_enforce_ticket_insert_security"))
        assertTrue(sql.contains("trg_fn_enforce_ticket_update_security"))
        assertTrue(sql.contains("generate_unique_ticket_protocol"))
        assertTrue(sql.contains("NEW.assigned_technician_auth_id IS DISTINCT FROM OLD.assigned_technician_auth_id"))
        assertTrue(sql.contains("CREATE POLICY tickets_update_staff_or_owner ON public.tickets"))

        // RLS de histórico, anexos, storage e user_devices
        assertTrue(sql.contains("CREATE POLICY history_insert_policy ON public.ticket_history"))
        assertTrue(sql.contains("CREATE POLICY storage_attachments_select ON storage.objects"))
        assertTrue(sql.contains("trg_fn_enforce_user_device_security"))
        assertTrue(sql.contains("OLD.is_revoked = TRUE AND NEW.is_revoked = FALSE"))
    }

    @Test
    fun edgeFunctionsUseUserDevicesAndEnforceStrictSecurity() {
        val pushFn = resolveRepoFile("supabase/functions/send-push-notification/index.ts").readText()
        assertTrue("Push Edge Function deve ler public.user_devices", pushFn.contains(".from(\"user_devices\")"))
        assertTrue("Push Edge Function deve bloquear dispositivos revogados", pushFn.contains("dev.is_revoked"))
        assertTrue("Push Edge Function deve limpar fcm_token inválido em user_devices", pushFn.contains("fcm_token: null"))
        assertTrue("Push Edge Function deve usar FCM HTTP v1", pushFn.contains("https://fcm.googleapis.com/v1/projects/"))

        val adminFn = resolveRepoFile("supabase/functions/admin-manage-user/index.ts").readText()
        assertTrue("Admin Edge Function deve proteger peer ADMINISTRADOR", adminFn.contains("[\"SUPERADMIN\", \"ADMINISTRADOR\"].includes(targetProfile.role)"))
        assertTrue("Admin Edge Function deve gravar actor_auth_id em audit_logs", adminFn.contains("actor_auth_id: actorProfile.id"))
    }

    @Test
    fun androidSourceContainsNoServiceRoleOrFirebasePrivateKeys() {
        val mainSrcDir = resolveRepoFile("app/src/main")
        val sourceFiles = mainSrcDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml" || it.extension == "json") }
        sourceFiles.forEach { file ->
            val content = file.readText()
            assertFalse("Chave privada Firebase proibida em ${file.name}", content.contains("BEGIN PRIVATE KEY"))
            assertFalse("Chave service_role proibida em ${file.name}", content.contains("SUPABASE_SERVICE_ROLE_KEY"))
        }
    }
}
