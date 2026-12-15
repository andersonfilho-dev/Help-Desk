package com.example.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.ConnectivityBanner
import com.example.core.designsystem.ErrorRetryCard
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.domain.model.AppRelease
import com.example.domain.model.Ticket
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusOpen
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@Composable
fun DashboardScreen(
    uiState: HelpDeskUiState,
    onRefresh: () -> Unit,
    onOpenTicket: (String) -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenMaintenance: () -> Unit,
    onEnterUpdateMode: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val metrics = uiState.metrics

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Institutional Hero Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_dsup_banner_1797359977098),
                        contentDescription = stringResource(R.string.cd_hero_banner),
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        NavyDeep.copy(alpha = 0.94f),
                                        NavyDeep.copy(alpha = 0.72f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "HELP DESK — 4º DSup",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TechnicalCyan
                                )
                                Text(
                                    text = "Olá, ${profile.displayName}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${profile.identityDetail} • ${profile.role.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("dashboard_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.cd_refresh),
                                    tint = Color.White
                                )
                            }
                        }

                        if (uiState.isRefreshing) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp)),
                                color = TechnicalCyan
                            )
                        }
                    }
                }
            }
        }

        item {
            ConnectivityBanner(isOnline = uiState.isOnline, realtimeStatus = uiState.realtimeStatus)
        }

        val pendingRelease = uiState.latestRelease
        if (uiState.hasAvailableUpdate && pendingRelease != null) {
            item {
                UpdateAvailableBannerCard(
                    release = pendingRelease,
                    onEnterUpdateMode = onEnterUpdateMode
                )
            }
        }

        if (!uiState.errorMessage.isNullOrBlank()) {
            item {
                ErrorRetryCard(message = uiState.errorMessage, onRetry = onRefresh)
            }
        }

        // Quick Module Shortcuts (RBAC-aware)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (RbacPolicy.canViewReports(profile)) {
                    QuickActionTile(
                        title = "Relatórios",
                        icon = Icons.Filled.Assessment,
                        tint = TechnicalCyan,
                        onClick = onOpenReports,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_reports_tile")
                    )
                }
                QuickActionTile(
                    title = "Manutenção",
                    icon = Icons.Filled.Build,
                    tint = StatusWaiting,
                    onClick = onOpenMaintenance,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_maintenance_tile")
                )
                if (RbacPolicy.canAccessAdminPanel(profile)) {
                    QuickActionTile(
                        title = "Admin STI",
                        icon = Icons.Filled.AdminPanelSettings,
                        tint = BrassGold,
                        onClick = onOpenAdmin,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_admin_tile")
                    )
                }
            }
        }

        // KPI Grid — Chamados
        item {
            Text(
                text = "Indicadores de Chamados",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Total", metrics.totalTickets, Icons.Filled.ConfirmationNumber, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    KpiCard("Abertos", metrics.openTickets, Icons.Filled.ConfirmationNumber, StatusOpen, Modifier.weight(1f))
                    KpiCard("Em Andamento", metrics.inProgressTickets, Icons.Filled.PlayCircle, StatusInProgress, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Aguardando", metrics.waitingTickets, Icons.Filled.HourglassEmpty, StatusWaiting, Modifier.weight(1f))
                    KpiCard("Resolvidos", metrics.resolvedTickets, Icons.Filled.CheckCircle, StatusResolved, Modifier.weight(1f))
                    KpiCard("Atrasados", metrics.overdueTickets, Icons.Filled.Warning, StatusCritical, Modifier.weight(1f))
                }
            }
        }

        // KPI Grid — Parque & Equipe
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Equipamentos", metrics.totalAssets, Icons.Filled.Computer, TechnicalCyan, Modifier.weight(1f))
                KpiCard("Manutenção", metrics.assetsInMaintenance, Icons.Filled.Build, StatusWaiting, Modifier.weight(1f))
                KpiCard("Ativos / STI", metrics.activeUsers, Icons.Filled.Group, StatusResolved, Modifier.weight(1f))
            }
        }

        // Native Canvas Charts
        item {
            DistributionChartCard(
                title = "Chamados por Categoria",
                data = metrics.byCategory,
                barColor = TechnicalCyan
            )
        }

        item {
            DistributionChartCard(
                title = "Chamados por Prioridade",
                data = metrics.byPriority,
                barColor = BrassGold
            )
        }

        item {
            DistributionChartCard(
                title = "Chamados por Técnico Responsável",
                data = metrics.byTechnician,
                barColor = StatusInProgress
            )
        }

        // Últimas Atividades
        item {
            Text(
                text = "Últimas Atividades",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (uiState.tickets.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Text(
                        text = "Nenhum chamado registrado ainda no servidor.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(uiState.tickets.take(5), key = { it.id }) { ticket ->
                CompactActivityTicketCard(ticket = ticket, onClick = { onOpenTicket(ticket.id) })
            }
        }
    }
}

@Composable
private fun UpdateAvailableBannerCard(
    release: AppRelease,
    onEnterUpdateMode: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = BrassGold.copy(alpha = 0.14f)),
        border = BorderStroke(1.5.dp, BrassGold.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = BrassGold,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nova atualização disponível • v${release.versionName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = release.releaseNotes.ifBlank {
                            "Toque abaixo para entrar no Modo de Atualização, baixar e instalar a nova versão."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                onClick = onEnterUpdateMode,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrassGold,
                    contentColor = NavyDeep
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("dashboard_enter_update_mode_button")
            ) {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Entrar no Modo de Atualização", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = tint, modifier = Modifier.size(24.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DistributionChartCard(
    title: String,
    data: Map<String, Int>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (data.isEmpty()) {
                Text(
                    text = "Aguardando registros reais para exibir o gráfico.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxVal = (data.values.maxOrNull() ?: 1).coerceAtLeast(1)
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                data.entries.sortedByDescending { it.value }.take(6).forEach { (label, count) ->
                    val ratio = count.toFloat() / maxVal.toFloat()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                        ) {
                            drawRoundRect(
                                color = trackColor,
                                size = size,
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                            drawRoundRect(
                                color = barColor,
                                size = Size(size.width * ratio.coerceIn(0.05f, 1f), size.height),
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActivityTicketCard(
    ticket: Ticket,
    onClick: () -> Unit
) {
    val isCommandPriority = ticket.requesterRank.isCommandPriority && !ticket.status.isClosedOrDone
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCommandPriority) BrassGold.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            1.dp,
            if (isCommandPriority) BrassGold.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusPill(
                        text = if (ticket.requesterRank.isCommandPriority) "★ ${ticket.requesterRank.priorityBadgeLabel}" else ticket.requesterRank.code,
                        color = if (ticket.requesterRank.isCommandPriority) BrassGold else TechnicalCyan
                    )
                }
                StatusPill(text = ticket.status.label, color = ticketStatusColor(ticket.status))
            }
            Text(
                text = ticket.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${ticket.category.label} • ${ticket.sector}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(text = ticket.priority.label, color = ticketPriorityColor(ticket.priority))
            }
        }
    }
}
