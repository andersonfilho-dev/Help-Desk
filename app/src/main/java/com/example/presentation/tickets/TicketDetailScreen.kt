package com.example.presentation.tickets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.core.format.DateFormatters
import com.example.core.qr.AssetQrCodec
import com.example.domain.model.Asset
import com.example.domain.model.AssetType
import com.example.domain.model.MaintenanceStatus
import com.example.domain.model.MaintenanceType
import com.example.domain.model.Ticket
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.domain.policy.TicketAgingPolicy
import com.example.presentation.HelpDeskUiState
import com.example.presentation.chat.ChatComposerBar
import com.example.presentation.chat.ChatMessageBubble
import com.example.presentation.inventory.AssetQrLabelDialog
import com.example.presentation.inventory.MachineXRayCard
import com.example.presentation.inventory.QrScannerDialog
import com.example.presentation.inventory.RegisterMaintenanceDialog
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(
    ticketId: String,
    uiState: HelpDeskUiState,
    onLoadDetails: (String) -> Unit,
    onUpdateStatus: (Ticket, TicketStatus, String?) -> Unit,
    onAssignTechnician: (Ticket, String, String) -> Unit,
    onAddComment: (String, String, Boolean) -> Unit,
    onUploadAttachment: (String, Uri) -> Unit,
    onDeleteTicket: (String, () -> Unit) -> Unit,
    onAttachAsset: (Ticket, Asset) -> Unit = { _, _ -> },
    onRegisterMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onBack: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val candidateTicket = uiState.tickets.firstOrNull { it.id == ticketId }
        ?: uiState.selectedTicket?.takeIf { it.id == ticketId }
    val ticket = candidateTicket?.takeIf { RbacPolicy.canViewTicket(profile, it) }

    LaunchedEffect(ticketId) {
        onLoadDetails(ticketId)
    }

    if (ticket == null) {
        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            topBar = {
                TopAppBar(
                    title = { Text("Detalhe do Chamado") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    }
                )
            }
        ) { p ->
            if (uiState.isLoadingTicketDetail) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(p),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                EmptyStatePanel(
                    title = "Chamado não localizado",
                    subtitle = "Este chamado pode ter sido removido ou não está disponível para o seu perfil.",
                    modifier = Modifier.padding(p)
                )
            }
        }
        return
    }

    var selectedTab by remember(ticket.id) { mutableIntStateOf(0) }
    var commentText by remember(ticket.id) { mutableStateOf("") }
    var isInternalComment by remember(ticket.id) { mutableStateOf(false) }
    var solutionText by remember(ticket.id, ticket.solutionApplied) {
        mutableStateOf(ticket.solutionApplied.orEmpty())
    }
    var statusExpanded by remember { mutableStateOf(false) }
    var assignExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showQrLabelDialog by remember { mutableStateOf(false) }
    var showMaintenanceDialog by remember { mutableStateOf(false) }

    val linkedAsset = remember(ticket.assetId, uiState.assets) {
        ticket.assetId?.let { id -> uiState.assets.firstOrNull { it.id == id } }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUploadAttachment(ticket.id, uri)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onUploadAttachment(ticket.id, uri)
        }
    }

    val technicians = remember(uiState.allProfiles) {
        uiState.allProfiles.filter {
            it.role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(ticket.protocol, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono))
                        Text(ticket.category.label, style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (RbacPolicy.canDeleteTicket(profile)) {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.testTag("delete_ticket_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Excluir chamado", tint = StatusCritical)
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                AccentStatusCard(
                    accentColor = ticketStatusColor(ticket.status)
                ) {
                    val agingBadge = remember(ticket.id, ticket.status, ticket.openedAt) {
                        TicketAgingPolicy.compute(ticket)
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(ticket.status.label, ticketStatusColor(ticket.status))
                        StatusPill(ticket.priority.label, ticketPriorityColor(ticket.priority))
                        if (agingBadge != null) {
                            StatusPill(
                                text = agingBadge.label,
                                color = if (agingBadge.isUrgent) StatusCritical else StatusWaiting,
                                monospace = true
                            )
                        }
                    }
                    Text(ticket.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(ticket.description, style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Solicitante: ${ticket.requesterName} (${ticket.sector})", style = MaterialTheme.typography.bodySmall)
                            Text("Localização: ${ticket.location}", style = MaterialTheme.typography.bodySmall)
                            Text("Técnico: ${ticket.assignedTechnicianName ?: "Não atribuído"}", style = MaterialTheme.typography.bodySmall)
                            if (!ticket.assetLabel.isNullOrBlank()) {
                                Text("Equipamento: ${ticket.assetLabel}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Abertura: ${DateFormatters.formatDateTime(ticket.openedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!ticket.solutionApplied.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Solução aplicada: ${ticket.solutionApplied}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (linkedAsset != null || !ticket.assetLabel.isNullOrBlank() || RbacPolicy.canAttendTickets(profile)) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SectionHeader(
                                title = "Equipamento do Atendimento",
                                subtitle = if (linkedAsset != null) {
                                    "Dados técnicos puxados para agilizar o diagnóstico"
                                } else {
                                    "Leia o QR Code da máquina para vincular IP, setor e configuração"
                                },
                                accentColor = TechnicalCyan
                            )
                            if (linkedAsset != null) {
                                val linkedMaintCount = uiState.maintenanceRecords.count { it.assetId == linkedAsset.id }
                                val linkedOpenTickets = uiState.tickets.count {
                                    it.assetId == linkedAsset.id && it.id != ticket.id && !it.status.isClosedOrDone
                                }
                                MachineXRayCard(
                                    asset = linkedAsset,
                                    openTicketsCount = linkedOpenTickets,
                                    maintenanceCount = linkedMaintCount
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showQrLabelDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("ticket_detail_view_qr_button")
                                    ) {
                                        Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Etiqueta QR", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (RbacPolicy.canRegisterMaintenance(profile)) {
                                        FilledTonalButton(
                                            onClick = { showMaintenanceDialog = true },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("ticket_detail_register_maint_button")
                                        ) {
                                            Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Manutenção", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (RbacPolicy.canAttendTickets(profile)) {
                                    TextButton(
                                        onClick = { showQrScanner = true },
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .testTag("ticket_detail_swap_asset_qr_button")
                                    ) {
                                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Trocar máquina via QR")
                                    }
                                }
                            } else {
                                if (!ticket.assetLabel.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Equipamento informado: ${ticket.assetLabel}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                if (RbacPolicy.canAttendTickets(profile)) {
                                    FilledTonalButton(
                                        onClick = { showQrScanner = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("ticket_detail_link_asset_qr_button")
                                    ) {
                                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Vincular Máquina via QR")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                TicketTimelineCard(
                    ticket = ticket,
                    history = uiState.selectedTicketHistory
                )
            }

            if (ticket.requesterId == profile.id && ticket.status == TicketStatus.RESOLVIDO) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = StatusResolved.copy(alpha = 0.08f)),
                        border = BorderStroke(1.dp, StatusResolved.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("requester_resolution_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SectionHeader(
                                title = "Atendimento concluído pela STI",
                                subtitle = "Confirme se o problema foi resolvido ou reabra o chamado.",
                                accentColor = StatusResolved
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onUpdateStatus(ticket, TicketStatus.ENCERRADO, ticket.solutionApplied)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusResolved),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("confirm_close_ticket_button")
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Confirmar", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onUpdateStatus(ticket, TicketStatus.ABERTO, ticket.solutionApplied)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("reopen_ticket_button")
                                ) {
                                    Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reabrir", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (RbacPolicy.canAttendTickets(profile)) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SectionHeader(
                                title = "Ações de Atendimento STI",
                                accentColor = BrassGold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ticket.assignedTechnicianId != profile.id) {
                                    Button(
                                        onClick = { onAssignTechnician(ticket, profile.id, profile.displayName) },
                                        modifier = Modifier.weight(1f).testTag("claim_ticket_button")
                                    ) {
                                        Icon(Icons.Filled.Engineering, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Assumir")
                                    }
                                }
                                if (technicians.isNotEmpty()) {
                                    ExposedDropdownMenuBox(
                                        expanded = assignExpanded,
                                        onExpandedChange = { assignExpanded = it },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        OutlinedButton(
                                            onClick = { assignExpanded = true },
                                            modifier = Modifier.menuAnchor().fillMaxWidth()
                                        ) {
                                            Text("Atribuir Técnico", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        ExposedDropdownMenu(expanded = assignExpanded, onDismissRequest = { assignExpanded = false }) {
                                            technicians.forEach { tech ->
                                                DropdownMenuItem(
                                                    text = { Text("${tech.displayName} (${tech.role.label})") },
                                                    onClick = {
                                                        onAssignTechnician(ticket, tech.id, tech.displayName)
                                                        assignExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 1-tap progression actions
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (ticket.status == TicketStatus.ABERTO || ticket.status == TicketStatus.AGUARDANDO_ATENDIMENTO) {
                                    FilledTonalButton(
                                        onClick = {
                                            if (ticket.assignedTechnicianId != profile.id) {
                                                onAssignTechnician(ticket, profile.id, profile.displayName)
                                            }
                                            onUpdateStatus(ticket, TicketStatus.EM_ANDAMENTO, solutionText.ifBlank { null })
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("quick_start_ticket_button")
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp), tint = StatusInProgress)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Assumir e Iniciar")
                                    }
                                }
                                if (ticket.status == TicketStatus.EM_ANDAMENTO) {
                                    FilledTonalButton(
                                        onClick = {
                                            onUpdateStatus(ticket, TicketStatus.AGUARDANDO_USUARIO, solutionText.ifBlank { null })
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("quick_wait_user_button")
                                    ) {
                                        Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(18.dp), tint = StatusWaiting)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Aguardar Usuário")
                                    }
                                }
                                if (ticket.status == TicketStatus.AGUARDANDO_USUARIO || ticket.status == TicketStatus.AGUARDANDO_TERCEIRO) {
                                    FilledTonalButton(
                                        onClick = {
                                            onUpdateStatus(ticket, TicketStatus.EM_ANDAMENTO, solutionText.ifBlank { null })
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("quick_resume_ticket_button")
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp), tint = StatusInProgress)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Retomar")
                                    }
                                }
                                if (!ticket.status.isClosedOrDone && ticket.status != TicketStatus.RESOLVIDO) {
                                    Button(
                                        onClick = {
                                            onUpdateStatus(ticket, TicketStatus.RESOLVIDO, solutionText.ifBlank { null })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = StatusResolved),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("quick_resolve_ticket_button")
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Marcar Resolvido")
                                    }
                                }
                            }

                            val quickSolutions = remember {
                                listOf(
                                    "Reconfigurado na rede",
                                    "Atualizado / reiniciado",
                                    "Substituído equipamento",
                                    "Orientação ao usuário",
                                    "Aguardando peça"
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                quickSolutions.forEach { preset ->
                                    AssistChip(
                                        onClick = {
                                            val current = solutionText.trim()
                                            solutionText = when {
                                                current.isBlank() -> preset
                                                current.contains(preset, ignoreCase = true) -> current
                                                else -> "$current · $preset"
                                            }
                                        },
                                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = solutionText,
                                onValueChange = { solutionText = it },
                                label = { Text("Solução aplicada / Parecer técnico") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )

                            ExposedDropdownMenuBox(expanded = statusExpanded, onExpandedChange = { statusExpanded = it }) {
                                OutlinedTextField(
                                    value = ticket.status.label,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Alterar Status do Chamado") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                                    modifier = Modifier.menuAnchor().fillMaxWidth().testTag("ticket_status_dropdown")
                                )
                                ExposedDropdownMenu(expanded = statusExpanded, onDismissRequest = { statusExpanded = false }) {
                                    TicketStatus.entries.forEach { status ->
                                        DropdownMenuItem(
                                            text = { Text(status.label) },
                                            onClick = {
                                                onUpdateStatus(ticket, status, solutionText.ifBlank { null })
                                                statusExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(
                                title = "Anexos (${uiState.selectedTicketAttachments.size})",
                                accentColor = TechnicalCyan,
                                modifier = Modifier.weight(1f)
                            )
                            if (RbacPolicy.canCommentOnTicket(profile)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("attach_image_button")
                                    ) {
                                        Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Imagem")
                                    }
                                    OutlinedButton(
                                        onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("attach_pdf_button")
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("PDF")
                                    }
                                }
                            }
                        }
                        if (uiState.selectedTicketAttachments.isEmpty()) {
                            Text(
                                text = "Nenhum anexo vinculado. Limite 10 MB (JPG, PNG, WEBP ou PDF).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.selectedTicketAttachments.forEach { att ->
                                val isPdf = att.fileName.endsWith(".pdf", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconBadge(
                                            icon = if (isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.AttachFile,
                                            tint = if (isPdf) StatusCritical else TechnicalCyan,
                                            containerSize = 32.dp,
                                            iconSize = 16.dp,
                                            shape = RoundedCornerShape(9.dp)
                                        )
                                        Text(
                                            text = att.fileName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${(att.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Chat (${uiState.selectedTicketComments.size})", fontWeight = FontWeight.SemiBold) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Histórico (${uiState.selectedTicketHistory.size})", fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                if (uiState.selectedTicketComments.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            title = "Chat do chamado aberto",
                            subtitle = "Envie mensagens abaixo para conversar em tempo real com a equipe STI sobre este chamado."
                        )
                    }
                } else {
                    items(uiState.selectedTicketComments, key = { it.id }) { comment ->
                        ChatMessageBubble(
                            senderName = comment.authorName,
                            senderRole = comment.authorRole,
                            content = comment.content,
                            createdAt = comment.createdAt,
                            isMine = comment.authorId == profile.id,
                            isInternal = comment.isInternal
                        )
                    }
                }

                if (RbacPolicy.canCommentOnTicket(profile)) {
                    item {
                        ChatComposerBar(
                            messageText = commentText,
                            onMessageTextChange = { commentText = it },
                            onSend = {
                                onAddComment(ticket.id, commentText, isInternalComment)
                                commentText = ""
                            },
                            isSending = uiState.isLoading,
                            enabled = true,
                            placeholder = "Enviar mensagem no chamado...",
                            canToggleInternal = RbacPolicy.canAttendTickets(profile),
                            isInternal = isInternalComment,
                            onInternalChange = { isInternalComment = it },
                            inputTestTag = "ticket_comment_input",
                            sendButtonTestTag = "ticket_comment_send_button",
                            applyWindowInsets = false
                        )
                    }
                }
            } else {
                items(uiState.selectedTicketHistory, key = { it.id }) { entry ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            IconBadge(
                                icon = Icons.Filled.History,
                                tint = TechnicalCyan,
                                containerSize = 32.dp,
                                iconSize = 16.dp,
                                shape = RoundedCornerShape(9.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${entry.action} por ${entry.actorName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                if (!entry.previousValue.isNullOrBlank() || !entry.newValue.isNullOrBlank()) {
                                    Text(
                                        text = "${entry.previousValue.orEmpty()} → ${entry.newValue.orEmpty()}".trim(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = DateFormatters.formatDateTime(entry.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Excluir Chamado ${ticket.protocol}?") },
            text = { Text("Esta ação é irreversível e será validada pelas políticas administrativas do servidor.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteTicket(ticket.id, onBack)
                    }
                ) {
                    Text("Confirmar Exclusão")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Vincular Máquina via QR Code",
            onCodeScanned = { rawCode ->
                showQrScanner = false
                val parsed = AssetQrCodec.parseQrPayload(rawCode, uiState.assets)
                val fallbackCode = AssetQrCodec.extractSearchFallback(rawCode)
                val resolved = parsed.matchedAsset
                    ?: parsed.snapshot?.toAssetOrNull()
                    ?: Asset(
                        id = "qr_${fallbackCode.lowercase().hashCode()}",
                        patrimonyCode = fallbackCode,
                        identification = fallbackCode,
                        type = AssetType.OUTRO
                    )
                onAttachAsset(ticket, resolved)
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showQrLabelDialog && linkedAsset != null) {
        AssetQrLabelDialog(
            asset = linkedAsset,
            onDismiss = { showQrLabelDialog = false }
        )
    }

    if (showMaintenanceDialog && linkedAsset != null) {
        RegisterMaintenanceDialog(
            asset = linkedAsset,
            onDismiss = { showMaintenanceDialog = false },
            onSubmit = { type, desc, st, parts, obs, res ->
                onRegisterMaintenance(linkedAsset, type, desc, st, parts, obs, res) {
                    showMaintenanceDialog = false
                }
            }
        )
    }
}
