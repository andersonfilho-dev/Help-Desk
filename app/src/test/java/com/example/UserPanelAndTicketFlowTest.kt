package com.example

import com.example.core.firebase.FirestoreErrorHandler
import com.example.core.firebase.OperationType
import com.example.core.format.DateFormatters
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.data.remote.FirestoreTime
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
import com.example.domain.policy.TicketAgingPolicy
import com.example.presentation.dashboard.UserDashboardCalculator
import com.example.presentation.equipment.MyEquipmentFilter
import com.example.presentation.tickets.TicketFilterBucket
import com.example.presentation.tickets.TicketTimelineBuilder
import com.example.presentation.tickets.TicketWizardValidator
import com.example.presentation.tickets.TimelineStepState
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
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
        assertTrue(
            TicketCategory.entries.map { it.label }.containsAll(
                listOf("Hardware", "Software", "Rede", "Impressoras", "Sistemas", "Acesso e contas", "Telefonia", "Outros")
            )
        )

        assertNotNull(TicketWizardValidator.validateDescription("abc", "Descrição válida completa"))
        assertNotNull(TicketWizardValidator.validateDescription("Título válido", "curta"))
        assertNull(TicketWizardValidator.validateDescription("Impressora travada", "A impressora não responde na fila da rede"))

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

        assertNull(TicketWizardValidator.validateAttachment("image/jpeg", 512_000L, 0))
        assertNull(TicketWizardValidator.validateAttachment("application/pdf", 500_000L, 1))
        assertNotNull(TicketWizardValidator.validateAttachment("application/x-msdownload", 1000L, 0))
        assertNotNull(TicketWizardValidator.validateAttachment("image/png", 11L * 1024L * 1024L, 0))
        assertNotNull(TicketWizardValidator.validateAttachment("image/png", 1024L, TicketWizardValidator.MAX_ATTACHMENTS_COUNT))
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

        val noPatrimonyAsset = Asset(
            id = "a3",
            patrimonyCode = "",
            identification = "PC Recepção",
            type = AssetType.DESKTOP,
            sector = "STI",
            ipAddress = "10.67.12.22"
        )
        assertEquals("Sem patrimônio", noPatrimonyAsset.displayPatrimony)
        assertEquals("STI", noPatrimonyAsset.displayPlace)
        assertEquals(1, MyEquipmentFilter.associatedWithUserOrSector(listOf(noPatrimonyAsset), standardUser).size)
        assertTrue(AssetType.DESKTOP.supportsNetworkIp)
        assertTrue(AssetType.NOTEBOOK.supportsNetworkIp)
        assertTrue(AssetType.IMPRESSORA.supportsNetworkIp)
        assertTrue(AssetType.ROTEADOR.supportsNetworkIp)
        assertTrue(AssetType.SWITCH.supportsNetworkIp)
        assertFalse(AssetType.MONITOR.supportsNetworkIp)
        assertFalse(AssetType.PERIFERICO.supportsNetworkIp)
    }

    @Test
    fun firestoreErrorHandlerTranslatesErrorsCleanlyAndHashesEmailsDeterministically() {
        val denied = FirebaseFirestoreException(
            "Missing or insufficient permissions",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val deniedMsg = FirestoreErrorHandler.toUserMessage(denied, OperationType.CREATE)
        assertTrue(deniedMsg.contains("permissão", ignoreCase = true))
        assertFalse(deniedMsg.contains("Missing or insufficient permissions"))

        val unauth = FirebaseFirestoreException(
            "Unauthenticated",
            FirebaseFirestoreException.Code.UNAUTHENTICATED
        )
        assertTrue(FirestoreErrorHandler.toUserMessage(unauth).contains("Google", ignoreCase = true))

        val net = FirebaseNetworkException("offline")
        assertTrue(FirestoreErrorHandler.toUserMessage(net).contains("conexão", ignoreCase = true))

        val hash1 = FirestoreTime.emailSha256Hex("  AnderBloxBR@Gmail.com ")
        val hash2 = FirestoreTime.emailSha256Hex("anderbloxbr@gmail.com")
        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
    }

    @Test
    fun ticketAgingPolicyComputesSlaBadgeAndUrgencyCorrectly() {
        val openedAtStr = "2026-12-16T08:00:00Z"
        val baseOpenedMs = DateFormatters.parseIsoDate(openedAtStr)!!.time

        val closedTicket = sampleTicket("3001", status = TicketStatus.ENCERRADO, openedAt = openedAtStr)
        assertNull(TicketAgingPolicy.compute(closedTicket, nowMillis = baseOpenedMs + 3_600_000L))

        val freshTicket = sampleTicket(
            id = "3002",
            status = TicketStatus.EM_ANDAMENTO,
            assignedTechnicianName = "Cb Silva",
            openedAt = openedAtStr
        ).copy(assignedTechnicianId = "tech-1")
        val freshBadge = TicketAgingPolicy.compute(freshTicket, nowMillis = baseOpenedMs + 2 * 3_600_000L)
        assertNotNull(freshBadge)
        assertEquals("Há 2h", freshBadge!!.label)
        assertFalse(freshBadge.isUrgent)

        val urgentUnassigned = sampleTicket("3003", status = TicketStatus.ABERTO, openedAt = openedAtStr)
        val unassignedBadge = TicketAgingPolicy.compute(urgentUnassigned, nowMillis = baseOpenedMs + 13 * 3_600_000L)
        assertNotNull(unassignedBadge)
        assertEquals("Há 13h", unassignedBadge!!.label)
        assertTrue(unassignedBadge.isUrgent)

        val highPrioUrgent = freshTicket.copy(priority = TicketPriority.ALTA)
        val highBadge = TicketAgingPolicy.compute(highPrioUrgent, nowMillis = baseOpenedMs + 5 * 3_600_000L)
        assertNotNull(highBadge)
        assertTrue(highBadge!!.isUrgent)
    }

    @Test
    fun assetQrCodecEncodesExtractsAndResolvesByIdPatrimonyOrSerial() {
        val assets = listOf(
            Asset(
                id = "asset-uuid-1",
                patrimonyCode = "PAT-401",
                identification = "Desktop Almoxarifado",
                serialNumber = "SN-DELL-99",
                type = AssetType.DESKTOP
            ),
            Asset(
                id = "asset-uuid-2",
                patrimonyCode = "",
                identification = "Notebook Plantão",
                serialNumber = "SN-LEN-12",
                type = AssetType.NOTEBOOK
            )
        )

        val payload = AssetQrCodec.encodePayload("asset-uuid-2")
        assertEquals("4dsup://asset/asset-uuid-2", payload)
        assertEquals("asset-uuid-2", AssetQrCodec.extractAssetId(payload))
        assertNull(AssetQrCodec.extractAssetId("PAT-401"))

        assertEquals("asset-uuid-2", AssetQrCodec.resolveAsset(payload, assets)?.id)
        assertEquals("asset-uuid-1", AssetQrCodec.resolveAsset("pat-401", assets)?.id)
        assertEquals("asset-uuid-2", AssetQrCodec.resolveAsset("SN-LEN-12", assets)?.id)
        assertNull(AssetQrCodec.resolveAsset("4dsup://asset/unknown", assets))

        val qrBitmap = AssetQrCodec.generateQrBitmap(payload, sizePx = 128)
        assertEquals(128, qrBitmap.width)
        assertEquals(128, qrBitmap.height)
    }

    @Test
    fun richQrPayloadCarriesAllMachineDetailsAndExportsPdfSheet() {
        val machine = Asset(
            id = "asset-sti-09",
            patrimonyCode = "",
            identification = "PC-STI-09",
            type = AssetType.DESKTOP,
            manufacturer = "Dell",
            model = "OptiPlex 7090",
            serialNumber = "SN-9090-BR",
            sector = "STI",
            location = "Sala 02",
            ipAddress = "10.67.12.49",
            responsibleName = "3º Sgt Azevedo",
            specsSummary = "i7 / 16GB / SSD 512GB"
        )

        val richPayload = AssetQrCodec.encodeRichPayload(machine)
        assertTrue(richPayload.startsWith("4dsup://asset/asset-sti-09?"))

        val snapshot = AssetQrCodec.extractSnapshot(richPayload)
        assertNotNull(snapshot)
        assertEquals("asset-sti-09", snapshot!!.id)
        assertEquals("PC-STI-09", snapshot.identification)
        assertEquals("Desktop", snapshot.typeLabel)
        assertEquals("STI", snapshot.sector)
        assertEquals("Sala 02", snapshot.location)
        assertEquals("10.67.12.49", snapshot.ipAddress)
        assertEquals("3º Sgt Azevedo", snapshot.responsibleName)
        assertEquals("Dell OptiPlex 7090", snapshot.brandModel)
        assertEquals("i7 / 16GB / SSD 512GB", snapshot.specsSummary)
        assertEquals("SN-9090-BR", snapshot.serialNumber)
        assertEquals("Sem patrimônio", snapshot.displayPatrimony)

        // When asset list does not contain the machine yet, snapshot reconstructs full Asset details offline
        val offlineScan = AssetQrCodec.parseQrPayload(richPayload, emptyList())
        assertNull(offlineScan.matchedAsset)
        val offlineAsset = offlineScan.snapshot?.toAssetOrNull()
        assertNotNull(offlineAsset)
        assertEquals("PC-STI-09", offlineAsset!!.identification)
        assertEquals("STI", offlineAsset.sector)
        assertEquals("10.67.12.49", offlineAsset.ipAddress)
        assertEquals("3º Sgt Azevedo", offlineAsset.responsibleName)

        // Custom avulso QR also roundtrips cleanly
        val customSnapshot = QrAssetSnapshot(
            identification = "Impressora Protocolo",
            typeLabel = "Impressora",
            sector = "Protocolo",
            location = "Balcão",
            ipAddress = "10.67.12.90",
            responsibleName = "Cb Souza"
        )
        val customPayload = AssetQrCodec.encodeSnapshotPayload(customSnapshot)
        val parsedCustom = AssetQrCodec.parseQrPayload(customPayload, emptyList())
        assertTrue(parsedCustom.snapshot?.hasRichFields == true)
        assertEquals("Impressora Protocolo", parsedCustom.snapshot?.identification)
        assertEquals("10.67.12.90", parsedCustom.snapshot?.ipAddress)

        // Verify rich sticker bitmap renders with expected 940x520 dimensions
        val stickerBitmap = AssetQrCodec.renderStickerBitmap(QrAssetSnapshot.fromAsset(machine))
        assertEquals(940, stickerBitmap.width)
        assertEquals(520, stickerBitmap.height)
    }
}
