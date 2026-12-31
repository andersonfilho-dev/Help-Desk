package com.example.presentation.tickets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.core.designsystem.ClearableSearchField
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.InstitutionalHeaderBand
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.core.format.DateFormatters
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.core.qr.QrScanResult
import com.example.domain.model.Asset
import com.example.domain.model.Ticket
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.policy.RbacPolicy
import com.example.domain.policy.TicketAgingPolicy
import com.example.presentation.HelpDeskUiState
import com.example.presentation.inventory.AssetQrLabelDialog
import com.example.presentation.inventory.QrScannerDialog
import com.example.presentation.inventory.ScannedAssetSummaryDialog
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

enum class TicketFilterBucket(val label: String) {
    ALL("Todos"),
    OPEN("Abertos"),
    IN_PROGRESS("Em andamento"),
    WAITING("Aguardando"),
    RESOLVED("Resolvidos"),
    CLOSED("Encerrados");

    fun matches(status: TicketStatus): Boolean = when (this) {
        ALL -> true
        OPEN -> status == TicketStatus.ABERTO || status == TicketStatus.AGUARDANDO_ATENDIMENTO
        IN_PROGRESS -> status == TicketStatus.EM_ANDAMENTO
        WAITING -> status == TicketStatus.AGUARDANDO_USUARIO || status == TicketStatus.AGUARDANDO_TERCEIRO
        RESOLVED -> status == TicketStatus.RESOLVIDO
        CLOSED -> status == TicketStatus.ENCERRADO || status == TicketStatus.CANCELADO
    }
}

@Composable
fun TicketsListScreen(
    uiState: HelpDeskUiState,
    initialFilterBucket: TicketFilterBucket? = null,
    onConsumeInitialFilter: () -> Unit = {},
    onSelectTicket: (String) -> Unit,
    onOpenCreateWizard: () -> Unit,
    onOpenCreateWizardWithAsset: (Asset) -> Unit = {},
    onOpenCreateWizardWithCode: (String) -> Unit = {}
) {
    val profile = uiState.currentProfile ?: return
    val isStandardUser = RbacPolicy.isStandardUser(profile)

    var searchQuery by remember { mutableStateOf("") }
    var selectedBucket by remember { mutableStateOf(initialFilterBucket ?: TicketFilterBucket.ALL) }
    var selectedPriority by remember { mutableStateOf<TicketPriority?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var scannedResult by remember { mutableStateOf<QrScanResult?>(null) }
    var qrLabelSnapshot by remember { mutableStateOf<QrAssetSnapshot?>(null) }

    LaunchedEffect(initialFilterBucket) {
        if (initialFilterBucket != null) {
            selectedBucket = initialFilterBucket
            onConsumeInitialFilter()
        }
    }

    val visibleTickets = remember(uiState.tickets, profile.id, isStandardUser) {
        if (isStandardUser) {
            uiState.tickets.filter { it.requesterId == profile.id }
        } else {
            uiState.tickets
        }
    }

    val filtered = remember(visibleTickets, searchQuery, selectedBucket, selectedPriority) {
        visibleTickets.filter { t ->
            val matchesQuery = searchQuery.isBlank() ||
                t.protocol.contains(searchQuery, ignoreCase = true) ||
                t.title.contains(searchQuery, ignoreCase = true) ||
                t.sector.contains(searchQuery, ignoreCase = true) ||
                t.location.contains(searchQuery, ignoreCase = true) ||
                t.requesterName.contains(searchQuery, ignoreCase = true) ||
                t.requesterRank.code.contains(searchQuery, ignoreCase = true) ||
                t.assetLabel.orEmpty().contains(searchQuery, ignoreCase = true) ||
                t.assetId.orEmpty().contains(searchQuery, ignoreCase = true)
            val matchesBucket = selectedBucket.matches(t.status)
            val matchesPriority = selectedPriority == null || t.priority == selectedPriority
            matchesQuery && matchesBucket && matchesPriority
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            if (RbacPolicy.canCreateTicket(profile)) {
                FloatingActionButton(
                    onClick = onOpenCreateWizard,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("create_ticket_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_create_ticket))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InstitutionalHeaderBand(
                    title = if (isStandardUser) "Meus Chamados" else "Central de Chamados",
                    subtitle = if (isStandardUser) {
                        "Acompanhe suas solicitações e interações com a STI"
                    } else {
                        "Fila operacional priorizada do 4º DSup"
                    },
                    badgeText = "HELP DESK • 4º DSup",
                    badgeColor = BrassGold,
                    trailingContent = {
                        StatusPill(
                            text = "${filtered.size}",
                            color = TechnicalCyan,
                            monospace = true
                        )
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClearableSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = if (isStandardUser) {
                            "Buscar por protocolo, título ou máquina..."
                        } else {
                            "Buscar por protocolo, título, setor ou máquina..."
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tickets_search_input")
                    )
                    FilledTonalIconButton(
                        onClick = { showQrScanner = true },
                        modifier = Modifier.testTag("tickets_scan_qr_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.cd_scan_qr)
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TicketFilterBucket.entries.forEach { bucket ->
                        val count = visibleTickets.count { bucket.matches(it.status) }
                        FilterChip(
                            selected = selectedBucket == bucket,
                            onClick = { selectedBucket = bucket },
                            label = { Text("${bucket.label} ($count)") },
                            modifier = Modifier.testTag("ticket_filter_${bucket.name.lowercase()}")
                        )
                    }
                }
                if (!isStandardUser) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TicketPriority.entries.forEach { prio ->
                            FilterChip(
                                selected = selectedPriority == prio,
                                onClick = { selectedPriority = if (selectedPriority == prio) null else prio },
                                label = { Text("Prioridade: ${prio.label}") }
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                val hasActiveFilters = selectedBucket != TicketFilterBucket.ALL ||
                    selectedPriority != null ||
                    searchQuery.isNotBlank()
                EmptyStatePanel(
                    title = "Nenhum chamado encontrado",
                    subtitle = if (!hasActiveFilters) {
                        "Você ainda não possui chamados registrados. Abra um novo chamado para a equipe STI."
                    } else {
                        "Nenhum chamado corresponde aos filtros selecionados."
                    },
                    actionLabel = when {
                        hasActiveFilters -> "Limpar filtros"
                        RbacPolicy.canCreateTicket(profile) -> "Abrir Novo Chamado"
                        else -> null
                    },
                    onAction = when {
                        hasActiveFilters -> ({
                            searchQuery = ""
                            selectedBucket = TicketFilterBucket.ALL
                            selectedPriority = null
                        })
                        RbacPolicy.canCreateTicket(profile) -> onOpenCreateWizard
                        else -> null
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { ticket ->
                        TicketListCard(
                            ticket = ticket,
                            isStandardUser = isStandardUser,
                            onClick = { onSelectTicket(ticket.id) }
                        )
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Ler QR Code da Máquina",
            onCodeScanned = { rawCode ->
                showQrScanner = false
                scannedResult = AssetQrCodec.parseQrPayload(rawCode, uiState.assets)
            },
            onDismiss = { showQrScanner = false }
        )
    }

    scannedResult?.let { result ->
        val matched = result.matchedAsset
        val openTickets = matched?.let { m ->
            uiState.tickets.count { it.assetId == m.id && !it.status.isClosedOrDone }
        } ?: 0
        val maintCount = matched?.let { m ->
            uiState.maintenanceRecords.count { it.assetId == m.id }
        } ?: 0
        ScannedAssetSummaryDialog(
            scanResult = result,
            canManageInventory = false,
            relatedOpenTicketsCount = openTickets,
            maintenanceCount = maintCount,
            onOpenTicketForAsset = { asset ->
                scannedResult = null
                onOpenCreateWizardWithAsset(asset)
            },
            onShowQrLabel = { snapshot ->
                qrLabelSnapshot = snapshot
            },
            onOpenTicketWithManualCode = { code ->
                scannedResult = null
                onOpenCreateWizardWithCode(code)
            },
            onDismiss = { scannedResult = null }
        )
    }

    qrLabelSnapshot?.let { snap ->
        AssetQrLabelDialog(
            snapshot = snap,
            onDismiss = { qrLabelSnapshot = null }
        )
    }
}

@Composable
private fun TicketListCard(
    ticket: Ticket,
    isStandardUser: Boolean,
    onClick: () -> Unit
) {
    val isCommandPriority = !isStandardUser && ticket.requesterRank.isCommandPriority && !ticket.status.isClosedOrDone
    val statusColor = ticketStatusColor(ticket.status)
    val accent = if (isCommandPriority) BrassGold else statusColor
    val agingBadge = remember(ticket.id, ticket.status, ticket.openedAt) {
        TicketAgingPolicy.compute(ticket)
    }

    AccentStatusCard(
        accentColor = accent,
        onClick = onClick,
        containerColor = if (isCommandPriority) BrassGold.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("ticket_card_${ticket.protocol}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (!isStandardUser) {
                    StatusPill(
                        text = if (ticket.requesterRank.isCommandPriority) "PRIORIDADE ${ticket.requesterRank.priorityBadgeLabel}" else ticket.requesterRank.code,
                        color = if (ticket.requesterRank.isCommandPriority) BrassGold else TechnicalCyan
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (agingBadge != null) {
                    StatusPill(
                        text = agingBadge.label,
                        color = if (agingBadge.isUrgent) StatusCritical else StatusWaiting,
                        monospace = true
                    )
                }
                StatusPill(text = ticket.status.label, color = statusColor)
            }
        }
        Text(
            text = ticket.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = ticket.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isStandardUser) {
                        "${ticket.category.label} · ${ticket.location}"
                    } else {
                        "Solicitante: ${ticket.requesterName} • ${ticket.sector}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Aberto: ${DateFormatters.formatShortDate(ticket.openedAt)} · Atualizado: ${DateFormatters.formatRelative(ticket.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Técnico: ${ticket.assignedTechnicianName ?: "Aguardando atribuição"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(text = ticket.priority.label, color = ticketPriorityColor(ticket.priority))
        }
    }
}
