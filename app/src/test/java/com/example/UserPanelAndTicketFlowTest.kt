package com.example

import com.example.data.remote.CreateTicketDto
import com.example.data.remote.SupabaseErrorParser
import com.example.domain.model.AccountStatus
import com.example.domain.model.Asset
import com.example.domain.model.AssetCondition
import com.example.domain.model.AssetStatus
import com.example.domain.model.AssetType
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketHistoryEntry
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.presentation.dashboard.UserDashboardCalculator
import com.example.presentation.equipment.MyEquipmentFilter
import com.example.presentation.profile.PasswordChangeValidator
import com.example.presentation.tickets.TicketFilterBucket
import com.example.presentation.tickets.TicketTimelineBuilder
import com.example.presentation.tickets.TicketWizardValidator
import com.example.presentation.tickets.TimelineStepState
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserPanelAndTicketFlowTest {

    private val standardUser = UserProfile(
        id = "user-1",
        fullName = "Carlos Eduardo Azevedo",
        email = "azevedo@4dsup.eb.mil.br",
        sector = "STI",
        role = UserRole.USUARIO,
        status = AccountStatus.APROVADO,
        bond = EmploymentBond.MILITAR,
        rank = MilitaryRank.SGT_3,
        warName = "Azevedo"
    )

    private val technicianUser = standardUser.copy(
        id = "tech-1",
        role = UserRole.TECNICO,
        warName = "Silva"
    )

    private fun sampleTicket(
        id: String,
        requesterId: String = "user-1",
        status: TicketStatus = TicketStatus.ABERTO,
        assignedTechnicianName: String? = null,
        location: String = "STI — Sala 04",
        openedAt: String = "2026-12-16T08:00:00Z"
    ) = Ticket(
        id = id,
        protocol = "STI-2026-$id",
        requesterId = requesterId,
        requesterName = "3º Sgt Azevedo",
        requesterRank = MilitaryRank.SGT_3,
        sector = "STI",
        location = location,
        title = "Problema teste $id",
        description = "Descrição detalhada do chamado $id",
        category = TicketCategory.HARDWARE,
        priority = TicketPriority.MEDIA,
        assignedTechnicianName = assignedTechnicianName,
        status = status,
        openedAt = openedAt,
        updatedAt = openedAt
    )

    @Test
    fun userDashboardGreetingSubtitleAndKpisReflectOwnTicketsOnly() {
        assertEquals("Azevedo", UserDashboardCalculator.greetingName(standardUser))
        assertEquals("3º Sgt · STI", UserDashboardCalculator.subtitleLine(standardUser))

        val tickets = listOf(
            sampleTicket("1001", requesterId = "user-1", status = TicketStatus.ABERTO),
            sampleTicket("1002", requesterId = "user-1", status = TicketStatus.AGUARDANDO_ATENDIMENTO),
            sampleTicket("1003", requesterId = "user-1", status = TicketStatus.EM_ANDAMENTO),
            sampleTicket("1004", requesterId = "user-1", status = TicketStatus.AGUARDANDO_USUARIO),
            sampleTicket("1005", requesterId = "user-1", status = TicketStatus.RESOLVIDO),
            sampleTicket("1006", requesterId = "user-1", status = TicketStatus.ENCERRADO),
            sampleTicket("9999", requesterId = "other-user", status = TicketStatus.ABERTO)
        )

        val own = UserDashboardCalculator.filterUserTickets(tickets, "user-1")
        assertEquals(6, own.size)

        val summary = UserDashboardCalculator.computeSummary(own)
        assertEquals(2, summary.openCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(1, summary.waitingUserCount)
        assertEquals(2, summary.resolvedCount)
    }

    @Test
    fun ticketFilterBucketsMatchExpectedStatuses() {
        assertTrue(TicketFilterBucket.OPEN.matches(TicketStatus.ABERTO))
        assertTrue(TicketFilterBucket.OPEN.matches(TicketStatus.AGUARDANDO_ATENDIMENTO))
        assertFalse(TicketFilterBucket.OPEN.matches(TicketStatus.EM_ANDAMENTO))

        assertTrue(TicketFilterBucket.IN_PROGRESS.matches(TicketStatus.EM_ANDAMENTO))
        assertTrue(TicketFilterBucket.WAITING.matches(TicketStatus.AGUARDANDO_USUARIO))
        assertTrue(TicketFilterBucket.WAITING.matches(TicketStatus.AGUARDANDO_TERCEIRO))
        assertTrue(TicketFilterBucket.RESOLVED.matches(TicketStatus.RESOLVIDO))
        assertTrue(TicketFilterBucket.CLOSED.matches(TicketStatus.ENCERRADO))
        assertTrue(TicketFilterBucket.CLOSED.matches(TicketStatus.CANCELADO))
    }

    @Test
    fun wizardValidatesAll8CategoriesDescriptionMandatoryLocationAndAttachments() {
        assertEquals(8, TicketCategory.entries.size)
        assertTrue(TicketCategory.entries.map { it.label }.containsAll(
            listOf("Hardware", "Software", "Rede", "Impressoras", "Sistemas", "Acesso e contas", "Telefonia", "Outros")
        ))

        assertNotNull(TicketWizardValidator.validateDescription("abc", "Descrição válida completa"))
        assertNotNull(TicketWizardValidator.validateDescription("Título válido", "curta"))
        assertNull(TicketWizardValidator.validateDescription("Impressora travada", "A impressora não responde na fila da rede"))

        // Mandatory location validation (never invents default, never allows empty)
        assertNotNull(TicketWizardValidator.validateLocation("", "Sala 01", false, ""))
        assertNotNull(TicketWizardValidator.validateLocation("STI", "", false, ""))
        assertNotNull(TicketWizardValidator.validateLocation("STI", "", true, "ab"))
        assertNull(TicketWizardValidator.validateLocation("STI", "Sala 04", false, ""))
        assertEquals(
            "STI — Sala 04",
            TicketWizardValidator.buildLocationValue("STI", "Sala 04", false, "")
        )
        assertEquals(
            "Depósito B — Guichê 2",
            TicketWizardValidator.buildLocationValue("STI", "", true, "Depósito B — Guichê 2")
        )

        // Attachments validation
        assertNull(TicketWizardValidator.validateAttachment("image/jpeg", 512_000L, 0))
        assertNull(TicketWizardValidator.validateAttachment("application/pdf", 2_000_000L, 1))
        assertNotNull(TicketWizardValidator.validateAttachment("application/x-msdownload", 1000L, 0))
        assertNotNull(TicketWizardValidator.validateAttachment("image/png", 11L * 1024L * 1024L, 0))
        assertNotNull(TicketWizardValidator.validateAttachment("image/png", 1024L, TicketWizardValidator.MAX_ATTACHMENTS_COUNT))
    }

    @Test
    fun createTicketDtoSerializesNonNullLocationAndProtocol() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val dto = CreateTicketDto(
            protocol = "STI-2026-4321",
            requesterId = "user-1",
            requesterName = "3º Sgt Azevedo",
            requesterRankCode = "3º SGT",
            requesterRankLevel = 50,
            sector = "STI",
            location = "STI — Sala 04",
            title = "Sem acesso ao sistema",
            description = "Ao autenticar no sistema interno apresenta erro de sessão.",
            category = TicketCategory.SISTEMAS.apiValue,
            priority = TicketPriority.ALTA.apiValue
        )
        val json = moshi.adapter(CreateTicketDto::class.java).toJson(dto)
        assertTrue(json.contains("\"protocol\":\"STI-2026-4321\""))
        assertTrue(json.contains("\"location\":\"STI — Sala 04\""))
        assertFalse(json.contains("\"location\":null"))
    }

    @Test
    fun timelineReflectsRealHistoryWithoutFabricatingWaitingUserStep() {
        val openTicket = sampleTicket("2001", status = TicketStatus.ABERTO)
        val openSteps = TicketTimelineBuilder.build(openTicket, emptyList())
        assertTrue(openSteps.none { it.id == "waiting_user" })
        assertEquals(TimelineStepState.COMPLETED, openSteps.first { it.id == "received" }.state)
        assertEquals(TimelineStepState.CURRENT, openSteps.first { it.id == "waiting_queue" }.state)

        val waitingTicket = sampleTicket(
            id = "2002",
            status = TicketStatus.AGUARDANDO_USUARIO,
            assignedTechnicianName = "Cb Silva"
        )
        val history = listOf(
            TicketHistoryEntry(
                id = "h1",
                ticketId = "2002",
                actorId = "tech-1",
                actorName = "Cb Silva",
                action = "Técnico atribuído",
                newValue = "Cb Silva",
                createdAt = "2026-12-16T09:00:00Z"
            ),
            TicketHistoryEntry(
                id = "h2",
                ticketId = "2002",
                actorId = "tech-1",
                actorName = "Cb Silva",
                action = "Status atualizado",
                previousValue = "Em andamento",
                newValue = "Aguardando usuário",
                createdAt = "2026-12-16T10:15:00Z"
            )
        )
        val waitingSteps = TicketTimelineBuilder.build(waitingTicket, history)
        val waitStep = waitingSteps.firstOrNull { it.id == "waiting_user" }
        assertNotNull(waitStep)
        assertEquals(TimelineStepState.CURRENT, waitStep!!.state)
        assertEquals("2026-12-16T10:15:00Z", waitStep.timestamp)
    }

    @Test
    fun rbacStrictlySeparatesStandardUserFromStaffAndAdminCapabilities() {
        assertTrue(RbacPolicy.isStandardUser(standardUser))
        assertTrue(RbacPolicy.canCreateTicket(standardUser))
        assertTrue(RbacPolicy.canCommentOnTicket(standardUser))
        assertTrue(RbacPolicy.canViewOwnEquipment(standardUser))

        assertFalse(RbacPolicy.canAccessAdminPanel(standardUser))
        assertFalse(RbacPolicy.canAttendTickets(standardUser))
        assertFalse(RbacPolicy.canDeleteTicket(standardUser))
        assertFalse(RbacPolicy.canManageInventory(standardUser))
        assertFalse(RbacPolicy.canRegisterMaintenance(standardUser))
        assertFalse(RbacPolicy.canViewReports(standardUser))
        assertFalse(RbacPolicy.canSendBroadcastNotification(standardUser))

        assertFalse(RbacPolicy.isStandardUser(technicianUser))
        assertTrue(RbacPolicy.canAttendTickets(technicianUser))
    }

    @Test
    fun myEquipmentFilterMatchesSectorAndResponsibleUser() {
        val assets = listOf(
            Asset(
                id = "a1",
                patrimonyCode = "PAT-001",
                identification = "Desktop STI-01",
                type = AssetType.DESKTOP,
                manufacturer = "Dell",
                model = "OptiPlex",
                location = "STI — Sala 04",
                responsibleName = "3º Sgt Azevedo",
                conditionState = AssetCondition.BOM,
                status = AssetStatus.ATIVO
            ),
            Asset(
                id = "a2",
                patrimonyCode = "PAT-002",
                identification = "Impressora S4",
                type = AssetType.IMPRESSORA,
                manufacturer = "HP",
                model = "LaserJet",
                location = "4ª Seção — Logística",
                responsibleName = "1º Sgt Costa",
                conditionState = AssetCondition.BOM,
                status = AssetStatus.ATIVO
            )
        )
        val mine = MyEquipmentFilter.associatedWithUserOrSector(assets, standardUser)
        assertEquals(1, mine.size)
        assertEquals("PAT-001", mine.first().patrimonyCode)
    }

    @Test
    fun supabaseErrorParserTranslatesPostgresConstraintErrorsWithoutRawInternals() {
        val locationNotNull = SupabaseErrorParser.parse(
            400,
            """{"code":"23502","message":"null value in column \"location\" of relation \"tickets\" violates not-null constraint"}"""
        )
        assertTrue(locationNotNull.contains("localização", ignoreCase = true))
        assertFalse(locationNotNull.contains("violates not-null constraint"))

        val checkConstraint = SupabaseErrorParser.parse(
            400,
            """{"code":"23514","message":"new row for relation \"tickets\" violates check constraint \"tickets_status_check\""}"""
        )
        assertFalse(checkConstraint.contains("tickets_status_check"))

        val fkConstraint = SupabaseErrorParser.parse(
            409,
            """{"code":"23503","message":"insert or update on table \"tickets\" violates foreign key constraint \"tickets_asset_id_fkey\""}"""
        )
        assertFalse(fkConstraint.contains("tickets_asset_id_fkey"))
    }

    @Test
    fun passwordChangeValidatorEnforcesLengthAndConfirmationMatch() {
        assertNotNull(PasswordChangeValidator.validate("1234567", "1234567"))
        assertNotNull(PasswordChangeValidator.validate("SenhaForte1!", "OutraSenha1!"))
        assertNull(PasswordChangeValidator.validate("SenhaForte1!", "SenhaForte1!"))
    }
}
