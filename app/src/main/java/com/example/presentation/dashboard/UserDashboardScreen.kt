package com.example.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketStatusColor
import com.example.core.format.DateFormatters
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.core.qr.QrScanResult
import com.example.domain.model.Asset
import com.example.domain.model.Ticket
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserProfile
import com.example.presentation.HelpDeskUiState
import com.example.presentation.inventory.AssetQrLabelDialog
import com.example.presentation.inventory.QrScannerDialog
import com.example.presentation.inventory.ScannedAssetSummaryDialog
import com.example.presentation.tickets.TicketFilterBucket
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyElevated
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusOpen
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

data class UserTicketSummary(
    val openCount: Int,
    val inProgressCount: Int,
    val waitingUserCount: Int,
    val resolvedCount: Int
)

object UserDashboardCalculator {
    fun filterUserTickets(tickets: List<Ticket>, profileId: String): List<Ticket> =
        tickets
            .filter { it.requesterId == profileId }
            .sortedByDescending { it.updatedAt.ifBlank { it.openedAt } }

    fun computeSummary(userTickets: List<Ticket>): UserTicketSummary = UserTicketSummary(
        openCount = userTickets.count {
            it.status == TicketStatus.ABERTO || it.status == TicketStatus.AGUARDANDO_ATENDIMENTO
        },
        inProgressCount = userTickets.count { it.status == TicketStatus.EM_ANDAMENTO },
        waitingUserCount = userTickets.count { it.status == TicketStatus.AGUARDANDO_USUARIO },
        resolvedCount = userTickets.count {
            it.status == TicketStatus.RESOLVIDO || it.status == TicketStatus.ENCERRADO
        }
    )

    fun greetingName(profile: UserProfile): String {
        val cleanWar = profile.warName.trim()
        if (cleanWar.isNotBlank()) return cleanWar
        return profile.fullName.trim().substringBefore(" ").ifBlank { "Usuário" }
    }

    fun subtitleLine(profile: UserProfile): String {
        val rankOrBond = if (profile.bond.requiresMilitaryRank && profile.rank.isMilitary) {
            profile.rank.shortTitle
        } else {
            profile.bond.label
        }
        return "$rankOrBond · ${profile.sector}"
    }
}

@Composable
fun UserDashboardScreen(
    uiState: HelpDeskUiState,
    onRefresh: () -> Unit,
    onOpenNewTicket: () -> Unit,
    onOpenNewTicketWithAsset: (Asset) -> Unit = {},
    onOpenNewTicketWithCode: (String) -> Unit = {},
    onOpenTicketsWithFilter: (TicketFilterBucket) -> Unit,
    onOpenTicketDetail: (String) -> Unit,
    onOpenMyEquipment: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenChats: () -> Unit = {},
    onEnterUpdateMode: () -> Unit,
    onDismissOptionalUpdate: () -> Unit = {}
) {
    val profile = uiState.currentProfile ?: return
    val myTickets = remember(uiState.tickets, profile.id) {
        UserDashboardCalculator.filterUserTickets(uiState.tickets, profile.id)
    }
    val summary = remember(myTickets) {
        UserDashboardCalculator.computeSummary(myTickets)
    }
    val recentTickets = remember(myTickets) { myTickets.take(5) }
    var showQrScanner by remember { mutableStateOf(false) }
    var scannedResult by remember { mutableStateOf<QrScanResult?>(null) }
    var qrLabelSnapshot by remember { mutableStateOf<QrAssetSnapshot?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 4.1 Personalized Institutional Header
        item {
            UserHeaderCard(
                profile = profile,
                onOpenProfile = onOpenProfile
            )
        }

        if (uiState.isRefreshing) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (!uiState.isOnline) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusWaiting.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusWaiting.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusWaiting)
                        Text(
                            text = "Sem conexão com a internet. Os dados serão atualizados assim que o acesso retornar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        val rel = uiState.latestRelease
        if (rel != null && (uiState.showOptionalUpdateBanner || (uiState.hasAvailableUpdate && rel.isMandatory))) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = BrassGold.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("user_dashboard_update_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = BrassGold)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Atualização v${rel.versionName} disponível",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = rel.releaseNotes.ifBlank {
                                        "Uma nova versão do aplicativo foi publicada pela STI."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onEnterUpdateMode,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("user_dashboard_update_now_button")
                            ) {
                                Text("Atualizar")
                            }
                            if (!rel.isMandatory) {
                                OutlinedButton(
                                    onClick = onDismissOptionalUpdate,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("user_dashboard_update_later_button")
                                ) {
                                    Text("Agora não")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4.2 Highlighted Support Ticket CTA Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.2.dp, TechnicalCyan.copy(alpha = 0.42f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(colors = listOf(NavyHeroTop, NavyHeroBottom, NavyElevated)))
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(TechnicalCyan.copy(alpha = 0.24f), Color.Transparent),
                                    center = Offset(size.width * 0.92f, size.height * 0.15f),
                                    radius = size.width * 0.48f
                                ),
                                radius = size.width * 0.48f,
                                center = Offset(size.width * 0.92f, size.height * 0.15f)
                            )
                        }
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Filled.SupportAgent,
                                tint = TechnicalCyan,
                                containerSize = 46.dp,
                                iconSize = 26.dp,
                                shape = RoundedCornerShape(14.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Precisa de suporte?",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Abra um chamado e acompanhe o atendimento da equipe STI.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f)
                                )
                            }
                        }

                        Button(
                            onClick = onOpenNewTicket,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TechnicalCyan,
                                contentColor = NavyDeep
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("user_dashboard_open_ticket_button")
                        ) {
                            Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "ABRIR NOVO CHAMADO",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        FilledTonalButton(
                            onClick = { showQrScanner = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = BrassGold.copy(alpha = 0.22f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("user_dashboard_scan_qr_button")
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = BrassGold, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "LER QR CODE DA MÁQUINA",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenChats,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("user_dashboard_open_chat_button")
                        ) {
                            Icon(Icons.Filled.Forum, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (uiState.openSupportDeskChatsCount > 0) {
                                    "CHATS & PLANTÃO STI (${uiState.openSupportDeskChatsCount})"
                                } else {
                                    "FALAR COM O PLANTÃO STI"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 4.3 Ticket Summary Indicators (Clickable -> filtered Tickets list)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Resumo dos seus chamados",
                    subtitle = "Toque em um indicador para filtrar",
                    accentColor = TechnicalCyan
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UserMetricTile(
                        title = "Abertos",
                        value = summary.openCount,
                        accent = StatusOpen,
                        icon = Icons.Filled.ConfirmationNumber,
                        testTag = "user_kpi_open",
                        onClick = { onOpenTicketsWithFilter(TicketFilterBucket.OPEN) },
                        modifier = Modifier.weight(1f)
                    )
                    UserMetricTile(
                        title = "Em andamento",
                        value = summary.inProgressCount,
                        accent = StatusInProgress,
                        icon = Icons.Filled.SupportAgent,
                        testTag = "user_kpi_in_progress",
                        onClick = { onOpenTicketsWithFilter(TicketFilterBucket.IN_PROGRESS) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UserMetricTile(
                        title = "Aguardando você",
                        value = summary.waitingUserCount,
                        accent = StatusWaiting,
                        icon = Icons.Filled.HourglassTop,
                        testTag = "user_kpi_waiting",
                        onClick = { onOpenTicketsWithFilter(TicketFilterBucket.WAITING) },
                        modifier = Modifier.weight(1f)
                    )
                    UserMetricTile(
                        title = "Resolvidos",
                        value = summary.resolvedCount,
                        accent = StatusResolved,
                        icon = Icons.Filled.CheckCircle,
                        testTag = "user_kpi_resolved",
                        onClick = { onOpenTicketsWithFilter(TicketFilterBucket.RESOLVED) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4.5 Quick Access Shortcuts
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Acesso rápido",
                    accentColor = BrassGold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickAccessTile(
                        label = "Meus\nequipamentos",
                        icon = Icons.Filled.Computer,
                        accent = TechnicalCyan,
                        testTag = "quick_access_equipment",
                        onClick = onOpenMyEquipment,
                        modifier = Modifier.weight(1f)
                    )
                    QuickAccessTile(
                        label = "Histórico de\nchamados",
                        icon = Icons.Filled.History,
                        accent = StatusInProgress,
                        testTag = "quick_access_history",
                        onClick = { onOpenTicketsWithFilter(TicketFilterBucket.ALL) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickAccessTile(
                        label = "Meu\nperfil",
                        icon = Icons.Filled.Person,
                        accent = BrassGold,
                        testTag = "quick_access_profile",
                        onClick = onOpenProfile,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4.4 Recent User Tickets
        item {
            SectionHeader(
                title = "Chamados recentes",
                accentColor = StatusOpen,
                trailingContent = if (myTickets.isNotEmpty()) {
                    {
                        TextButton(
                            onClick = { onOpenTicketsWithFilter(TicketFilterBucket.ALL) },
                            modifier = Modifier.testTag("user_dashboard_view_all_tickets")
                        ) {
                            Text("Ver todos", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    null
                }
            )
        }

        if (recentTickets.isEmpty()) {
            item {
                EmptyStatePanel(
                    title = "Você ainda não abriu chamados",
                    subtitle = "Quando precisar de atendimento técnico, toque em Abrir Novo Chamado.",
                    actionLabel = "Abrir Novo Chamado",
                    onAction = onOpenNewTicket
                )
            }
        } else {
            items(recentTickets, key = { it.id }) { ticket ->
                UserRecentTicketCard(
                    ticket = ticket,
                    onClick = { onOpenTicketDetail(ticket.id) }
                )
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
                onOpenNewTicketWithAsset(asset)
            },
            onShowQrLabel = { snapshot ->
                qrLabelSnapshot = snapshot
            },
            onOpenTicketWithManualCode = { code ->
                scannedResult = null
                onOpenNewTicketWithCode(code)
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
private fun UserHeaderCard(
    profile: UserProfile,
    onOpenProfile: () -> Unit
) {
    val greetingName = remember(profile.warName, profile.fullName) {
        UserDashboardCalculator.greetingName(profile)
    }
    val subtitle = remember(profile.bond, profile.rank, profile.sector) {
        UserDashboardCalculator.subtitleLine(profile)
    }
    val initials = remember(greetingName) {
        val parts = greetingName.split(" ").filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
            greetingName.length >= 2 -> greetingName.take(2).uppercase()
            else -> "4D"
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = NavyDeep,
        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.25f)),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(BrassGold.copy(alpha = 0.16f), Color.Transparent),
                            center = Offset(size.width * 0.06f, size.height * 0.90f),
                            radius = size.width * 0.35f
                        ),
                        radius = size.width * 0.35f,
                        center = Offset(size.width * 0.06f, size.height * 0.90f)
                    )
                }
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onOpenProfile,
                    shape = CircleShape,
                    color = TechnicalCyan.copy(alpha = 0.18f),
                    border = BorderStroke(1.5.dp, BrassGold.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("user_header_avatar")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenProfile),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "HELP DESK — 4º DSup",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrassGold,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Olá, $greetingName!",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UserMetricTile(
    title: String,
    value: Int,
    accent: Color,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(
                        icon = icon,
                        tint = accent,
                        containerSize = 36.dp,
                        iconSize = 18.dp,
                        shape = RoundedCornerShape(10.dp)
                    )
                    Text(
                        text = value.toString(),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconBadge(
                icon = icon,
                tint = accent,
                containerSize = 42.dp,
                iconSize = 22.dp,
                shape = RoundedCornerShape(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UserRecentTicketCard(
    ticket: Ticket,
    onClick: () -> Unit
) {
    val statusColor = ticketStatusColor(ticket.status)
    AccentStatusCard(
        accentColor = statusColor,
        onClick = onClick,
        modifier = Modifier.testTag("user_recent_ticket_${ticket.protocol}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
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
            StatusPill(
                text = ticket.status.label,
                color = statusColor
            )
        }
        Text(
            text = ticket.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${ticket.category.label} · ${DateFormatters.formatShortDate(ticket.openedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = ticket.assignedTechnicianName?.let { "Técnico: $it" } ?: "Aguardando técnico",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
