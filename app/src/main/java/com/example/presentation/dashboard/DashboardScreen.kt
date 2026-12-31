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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.AppUpdatePolicy
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.ConnectivityBanner
import com.example.core.designsystem.ErrorRetryCard
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.core.qr.QrScanResult
import com.example.domain.model.AppRelease
import com.example.domain.model.Asset
import com.example.domain.model.MaintenanceStatus
import com.example.domain.model.MaintenanceType
import com.example.domain.model.Ticket
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.presentation.inventory.AssetQrLabelDialog
import com.example.presentation.inventory.QrScannerDialog
import com.example.presentation.inventory.RegisterMaintenanceDialog
import com.example.presentation.inventory.ScannedAssetSummaryDialog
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
    onOpenQrCenter: () -> Unit = {},
    onOpenTicketWithAsset: (Asset) -> Unit = {},
    onOpenTicketWithCode: (String) -> Unit = {},
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onOpenChats: () -> Unit = {},
    onOpenStiTeamChat: () -> Unit = {},
    onEnterUpdateMode: () -> Unit,
    onDismissOptionalUpdate: () -> Unit = {},
    onDismissAdminCandidate: () -> Unit = {},
    onPublishAppRelease: (
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        sha256Checksum: String?,
        publishImmediately: Boolean,
        onSuccess: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _ -> }
) {
    val profile = uiState.currentProfile ?: return
    val metrics = uiState.metrics
    var showQuickPublishDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var scannedResult by remember { mutableStateOf<QrScanResult?>(null) }
    var qrLabelSnapshot by remember { mutableStateOf<QrAssetSnapshot?>(null) }
    var maintTargetAsset by remember { mutableStateOf<Asset?>(null) }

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
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.28f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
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
                                        NavyDeep.copy(alpha = 0.96f),
                                        NavyDeep.copy(alpha = 0.78f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = BrassGold.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "HELP DESK — 4º DSup • STI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrassGold,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                )
                            }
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
                                color = Color.White.copy(alpha = 0.80f)
                            )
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

        if (uiState.showAdminCandidateBanner) {
            item {
                AdminNewVersionAlertCard(
                    latestPublished = uiState.latestRelease,
                    pendingDraft = uiState.pendingDraftRelease,
                    onPublishNow = { showQuickPublishDialog = true },
                    onDismiss = onDismissAdminCandidate
                )
            }
        }

        val pendingRelease = uiState.latestRelease
        if (pendingRelease != null && (uiState.showOptionalUpdateBanner || (uiState.hasAvailableUpdate && pendingRelease.isMandatory))) {
            item {
                UpdateAvailableBannerCard(
                    release = pendingRelease,
                    onEnterUpdateMode = onEnterUpdateMode,
                    onDismissOptional = onDismissOptionalUpdate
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        title = "Ler QR Máquina",
                        icon = Icons.Filled.QrCodeScanner,
                        tint = TechnicalCyan,
                        onClick = { showQrScanner = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_scan_qr_tile")
                    )
                    QuickActionTile(
                        title = "Gerar QR",
                        icon = Icons.Filled.QrCode2,
                        tint = BrassGold,
                        onClick = onOpenQrCenter,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_qr_center_tile")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (RbacPolicy.canAccessStiTeamChat(profile)) {
                        QuickActionTile(
                            title = "Equipe STI",
                            icon = Icons.Filled.Groups,
                            tint = BrassGold,
                            onClick = onOpenStiTeamChat,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_sti_team_chat_tile")
                        )
                    }
                    QuickActionTile(
                        title = if (uiState.openSupportDeskChatsCount > 0) {
                            "Chats (${uiState.openSupportDeskChatsCount})"
                        } else {
                            "Chats"
                        },
                        icon = Icons.Filled.Forum,
                        tint = TechnicalCyan,
                        onClick = onOpenChats,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_chats_tile")
                    )
                }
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
        }

        // KPI Grid — Chamados
        item {
            SectionHeader(
                title = "Indicadores de Chamados",
                subtitle = "Monitoramento operacional em tempo real",
                accentColor = TechnicalCyan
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
            SectionHeader(
                title = "Últimas Atividades",
                subtitle = "Chamados mais recentes na fila STI",
                accentColor = BrassGold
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
    if (showQuickPublishDialog) {
        val draft = uiState.pendingDraftRelease
        val initialCode = draft?.versionCode ?: BuildConfig.VERSION_CODE
        val initialName = draft?.versionName ?: BuildConfig.VERSION_NAME
        val initialUrl = draft?.downloadUrl ?: uiState.latestRelease?.downloadUrl.orEmpty()
        val initialNotes = draft?.releaseNotes.orEmpty()
        val initialMandatory = draft?.isMandatory ?: false
        val initialSha = draft?.sha256Checksum.orEmpty()

        var versionCodeText by remember(initialCode) { mutableStateOf(initialCode.toString()) }
        var versionNameText by remember(initialName) { mutableStateOf(initialName) }
        var downloadUrlText by remember(initialUrl) { mutableStateOf(initialUrl) }
        var releaseNotesText by remember(initialNotes) { mutableStateOf(initialNotes) }
        var sha256Text by remember(initialSha) { mutableStateOf(initialSha) }
        var isMandatory by remember(initialMandatory) { mutableStateOf(initialMandatory) }

        val parsedCode = versionCodeText.toIntOrNull() ?: 0
        val cleanSha = sha256Text.trim()
        val shaValid = cleanSha.isEmpty() || (cleanSha.length == 64 && cleanSha.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
        val canSubmit = !uiState.isLoading &&
            parsedCode > 0 &&
            versionNameText.trim().isNotEmpty() &&
            AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText) &&
            shaValid

        AlertDialog(
            onDismissRequest = { showQuickPublishDialog = false },
            title = { Text("Publicar Atualização para Todos", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Ao publicar, todos os aparelhos conectados serão notificados em tempo real.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = versionCodeText,
                            onValueChange = { versionCodeText = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("Build #") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = versionNameText,
                            onValueChange = { versionNameText = it.take(24) },
                            label = { Text("Versão") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                    OutlinedTextField(
                        value = downloadUrlText,
                        onValueChange = { downloadUrlText = it.take(500) },
                        label = { Text("Link HTTPS do APK *") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        isError = downloadUrlText.isNotBlank() && !AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sha256Text,
                        onValueChange = { sha256Text = it.filter { ch -> !ch.isWhitespace() }.take(64) },
                        label = { Text("SHA-256 (opcional)") },
                        singleLine = true,
                        isError = !shaValid,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = releaseNotesText,
                        onValueChange = { releaseNotesText = it.take(400) },
                        label = { Text("Novidades") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Atualização obrigatória", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isMandatory, onCheckedChange = { isMandatory = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPublishAppRelease(
                            parsedCode,
                            versionNameText.trim(),
                            downloadUrlText.trim(),
                            releaseNotesText.trim(),
                            isMandatory,
                            cleanSha.lowercase().ifBlank { null },
                            true
                        ) {
                            showQuickPublishDialog = false
                        }
                    },
                    enabled = canSubmit
                ) {
                    Text("Publicar e Notificar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickPublishDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Identificar Máquina via QR",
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
            canManageInventory = RbacPolicy.canManageInventory(profile),
            relatedOpenTicketsCount = openTickets,
            maintenanceCount = maintCount,
            onOpenTicketForAsset = { asset ->
                scannedResult = null
                onOpenTicketWithAsset(asset)
            },
            onShowQrLabel = { snapshot ->
                qrLabelSnapshot = snapshot
            },
            onRegisterMaintenance = if (RbacPolicy.canRegisterMaintenance(profile)) {
                { asset ->
                    scannedResult = null
                    maintTargetAsset = asset
                }
            } else {
                null
            },
            onOpenTicketWithManualCode = { code ->
                scannedResult = null
                onOpenTicketWithCode(code)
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

    maintTargetAsset?.let { target ->
        RegisterMaintenanceDialog(
            asset = target,
            onDismiss = { maintTargetAsset = null },
            onSubmit = { type, desc, st, parts, obs, res ->
                onCreateMaintenance(target, type, desc, st, parts, obs, res) {
                    maintTargetAsset = null
                }
            }
        )
    }
}

@Composable
private fun AdminNewVersionAlertCard(
    latestPublished: AppRelease?,
    pendingDraft: AppRelease?,
    onPublishNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDraft = pendingDraft != null && !pendingDraft.isPublished
    val targetVersionName = pendingDraft?.versionName ?: BuildConfig.VERSION_NAME
    val targetVersionCode = pendingDraft?.versionCode ?: BuildConfig.VERSION_CODE
    val serverLabel = latestPublished?.let { "v${it.versionName} (build ${it.versionCode})" } ?: "nenhuma publicada"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_new_version_alert_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = TechnicalCyan.copy(alpha = 0.14f)),
        border = BorderStroke(1.5.dp, TechnicalCyan.copy(alpha = 0.7f))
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
                    imageVector = Icons.Filled.Publish,
                    contentDescription = null,
                    tint = TechnicalCyan,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isDraft) {
                            "Versão v$targetVersionName aguardando publicação"
                        } else {
                            "Versão mais avançada detectada • v$targetVersionName (#$targetVersionCode)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Última no servidor: $serverLabel. Deseja publicar e notificar todos os aparelhos conectados?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPublishNow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_candidate_publish_button")
                ) {
                    Text("Publicar agora", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("admin_candidate_dismiss_button")
                ) {
                    Text("Agora não")
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableBannerCard(
    release: AppRelease,
    onEnterUpdateMode: () -> Unit,
    onDismissOptional: () -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onEnterUpdateMode,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrassGold,
                        contentColor = NavyDeep
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_enter_update_mode_button")
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Atualizar", fontWeight = FontWeight.Bold)
                }
                if (!release.isMandatory) {
                    OutlinedButton(
                        onClick = onDismissOptional,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("dashboard_dismiss_optional_update_button")
                    ) {
                        Text("Agora não")
                    }
                }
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
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconBadge(
                icon = icon,
                tint = tint,
                containerSize = 42.dp,
                iconSize = 22.dp,
                shape = RoundedCornerShape(13.dp),
                contentDescription = title
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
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
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconBadge(
                    icon = icon,
                    tint = accent,
                    containerSize = 30.dp,
                    iconSize = 16.dp,
                    shape = RoundedCornerShape(9.dp)
                )
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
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
}

@Composable
fun DistributionChartCard(
    title: String,
    data: Map<String, Int>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val totalCount = data.values.sum()
    Card(
        modifier = modifier.fillMaxWidth(),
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
                title = title,
                accentColor = barColor,
                trailingContent = if (totalCount > 0) {
                    {
                        StatusPill(
                            text = totalCount.toString(),
                            color = barColor,
                            monospace = true
                        )
                    }
                } else {
                    null
                }
            )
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
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = barColor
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
                            val fillWidth = size.width * ratio.coerceIn(0.05f, 1f)
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(barColor.copy(alpha = 0.78f), barColor)
                                ),
                                size = Size(fillWidth, size.height),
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
    val accent = if (isCommandPriority) BrassGold else ticketStatusColor(ticket.status)
    AccentStatusCard(
        accentColor = accent,
        onClick = onClick,
        containerColor = if (isCommandPriority) BrassGold.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface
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
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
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
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${ticket.category.label} • ${ticket.sector}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(text = ticket.priority.label, color = ticketPriorityColor(ticket.priority))
        }
    }
}
