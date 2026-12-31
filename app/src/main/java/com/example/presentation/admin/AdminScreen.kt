package com.example.presentation.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.accountStatusColor
import com.example.core.format.DateFormatters
import com.example.domain.model.AccountStatus
import com.example.domain.model.MilitaryRank
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.SectorOption
import com.example.domain.model.UserDevice
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.presentation.AdminApkVerifyState
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    uiState: HelpDeskUiState,
    onAdminAction: (action: String, targetUserId: String, newRole: UserRole?, deviceId: String?, reason: String?) -> Unit,
    onUpdateRank: (targetUserId: String, newRank: MilitaryRank) -> Unit,
    onAddSector: (String) -> Unit,
    onToggleSector: (SectorOption) -> Unit,
    onDeleteSector: (SectorOption) -> Unit,
    onToggleRankActive: (RankCatalogItem) -> Unit,
    onPublishAppRelease: (
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        sha256Checksum: String?,
        publishImmediately: Boolean,
        onSuccess: () -> Unit
    ) -> Unit,
    onVerifyApkUrl: (String, (String) -> Unit) -> Unit = { _, _ -> },
    onClearApkVerify: () -> Unit = {},
    onBack: () -> Unit
) {
    val actor = uiState.currentProfile
    if (!RbacPolicy.canAccessAdminPanel(actor)) {
        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            topBar = {
                TopAppBar(
                    title = { Text("Administração") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    }
                )
            }
        ) { p ->
            EmptyStatePanel(
                title = "Acesso restrito",
                subtitle = "Apenas Administradores e Superadmins podem acessar o painel administrativo.",
                modifier = Modifier.padding(p)
            )
        }
        return
    }

    var tabIndex by remember { mutableIntStateOf(0) }
    var statusFilter by remember { mutableStateOf<AccountStatus?>(AccountStatus.PENDENTE) }
    var roleDialogTargetId by remember { mutableStateOf<String?>(null) }
    var rankDialogTargetId by remember { mutableStateOf<String?>(null) }
    var devicesDialogTargetId by remember { mutableStateOf<String?>(null) }
    var deleteDialogTargetId by remember { mutableStateOf<String?>(null) }
    var deleteReason by remember { mutableStateOf("") }

    val filteredUsers = remember(uiState.allProfiles, statusFilter) {
        uiState.allProfiles.filter { statusFilter == null || it.status == statusFilter }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = { Text("Painel Administrativo STI") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            TabRow(selectedTabIndex = tabIndex) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("Usuários (${uiState.allProfiles.size})") }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("Cadastros") }
                )
                Tab(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    text = { Text("Auditoria (${uiState.auditLogs.size})") }
                )
            }

            if (tabIndex == 0) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("Todos") }
                    )
                    AccountStatus.entries.forEach { st ->
                        val count = uiState.allProfiles.count { it.status == st }
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text("${st.label.substringBefore(" ")} ($count)") }
                        )
                    }
                }

                if (filteredUsers.isEmpty()) {
                    EmptyStatePanel(
                        title = "Nenhum usuário neste filtro",
                        subtitle = "Alterne os filtros acima para consultar usuários pendentes, aprovados, rejeitados ou suspensos."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredUsers, key = { it.id }) { user ->
                            val userDevices = uiState.userDevices.filter { it.userId == user.id }
                            AdminUserCard(
                                user = user,
                                deviceCount = userDevices.count { !it.isRevoked },
                                canManage = RbacPolicy.canManageUser(actor, user),
                                canManageRank = RbacPolicy.canManageUserRank(actor, user),
                                canDelete = RbacPolicy.canDeleteUser(actor, user),
                                onApprove = { onAdminAction("APPROVE", user.id, null, null, null) },
                                onReject = { onAdminAction("REJECT", user.id, null, null, "Rejeitado pela STI") },
                                onSuspend = { onAdminAction("SUSPEND", user.id, null, null, "Suspenso pela STI") },
                                onReactivate = { onAdminAction("REACTIVATE", user.id, null, null, null) },
                                onChangeRole = { roleDialogTargetId = user.id },
                                onChangeRank = { rankDialogTargetId = user.id },
                                onViewDevices = { devicesDialogTargetId = user.id },
                                onDelete = {
                                    deleteReason = ""
                                    deleteDialogTargetId = user.id
                                }
                            )
                        }
                    }
                }
            } else if (tabIndex == 1) {
                AdminCatalogTab(
                    sectors = uiState.sectors,
                    ranks = uiState.rankCatalog,
                    latestRelease = uiState.latestRelease,
                    pendingDraftRelease = uiState.pendingDraftRelease,
                    adminApkVerifyState = uiState.adminApkVerifyState,
                    isLoading = uiState.isLoading,
                    onAddSector = onAddSector,
                    onToggleSector = onToggleSector,
                    onDeleteSector = onDeleteSector,
                    onToggleRankActive = onToggleRankActive,
                    onVerifyApkUrl = onVerifyApkUrl,
                    onClearApkVerify = onClearApkVerify,
                    onPublishAppRelease = onPublishAppRelease
                )
            } else {
                if (uiState.auditLogs.isEmpty()) {
                    EmptyStatePanel(
                        title = "Sem registros de auditoria",
                        subtitle = "Toda aprovação, rejeição, suspensão, alteração de perfil e revogação de dispositivo é auditada aqui."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(uiState.auditLogs, key = { it.id }) { log ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    IconBadge(
                                        icon = Icons.Filled.History,
                                        tint = TechnicalCyan,
                                        containerSize = 36.dp,
                                        iconSize = 18.dp,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = "${log.action} • ${log.entityType}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            text = "Por ${log.actorEmail} em ${DateFormatters.formatDateTime(log.createdAt)}",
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
        }
    }

    val roleDialogTarget = roleDialogTargetId?.let { id -> uiState.allProfiles.firstOrNull { it.id == id } }
    roleDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { roleDialogTargetId = null },
            title = { Text("Alterar Perfil — ${target.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserRole.entries.filter { RbacPolicy.canAssignRole(actor, it) }.forEach { role ->
                        OutlinedButton(
                            onClick = {
                                onAdminAction("CHANGE_ROLE", target.id, role, null, null)
                                roleDialogTargetId = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(role.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { roleDialogTargetId = null }) { Text("Fechar") } }
        )
    }

    val devicesDialogTarget = devicesDialogTargetId?.let { id -> uiState.allProfiles.firstOrNull { it.id == id } }
    devicesDialogTarget?.let { target ->
        val devices = uiState.userDevices.filter { it.userId == target.id }
        AlertDialog(
            onDismissRequest = { devicesDialogTargetId = null },
            title = { Text("Dispositivos — ${target.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (devices.isEmpty()) {
                        Text("Nenhum dispositivo registrado para este usuário.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        devices.forEach { dev: UserDevice ->
                            Card(shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${dev.manufacturer} ${dev.model}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Android ${dev.androidVersion} (API ${dev.apiLevel}) • v${dev.appVersion}", style = MaterialTheme.typography.bodySmall)
                                    Text(dev.installationUuid, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                                    if (!dev.isRevoked && (target.id == actor!!.id || RbacPolicy.canManageUser(actor, target))) {
                                        TextButton(
                                            onClick = {
                                                onAdminAction("REVOKE_DEVICE", target.id, null, dev.id, null)
                                            }
                                        ) {
                                            Text("Revogar Dispositivo", color = StatusCritical)
                                        }
                                    } else if (dev.isRevoked) {
                                        StatusPill("Revogado", StatusCritical)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { devicesDialogTargetId = null }) { Text("Fechar") } }
        )
    }

    val deleteDialogTarget = deleteDialogTargetId?.let { id -> uiState.allProfiles.firstOrNull { it.id == id } }
    deleteDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteDialogTargetId = null },
            title = { Text("Excluir usuário permanentemente?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Você está prestes a remover a conta de ${target.fullName} (${target.email} • ${target.role.label}).",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "O perfil, dispositivos, notificações e credenciais de acesso serão apagados de forma irreversível. O histórico de chamados existentes será preservado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = deleteReason,
                        onValueChange = { deleteReason = it.take(180) },
                        label = { Text("Motivo da exclusão (opcional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_delete_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAdminAction(
                            "DELETE_USER",
                            target.id,
                            null,
                            null,
                            deleteReason.trim().ifBlank { null }
                        )
                        deleteDialogTargetId = null
                        deleteReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusCritical),
                    modifier = Modifier.testTag("confirm_delete_user_button")
                ) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogTargetId = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    val rankDialogTarget = rankDialogTargetId?.let { id -> uiState.allProfiles.firstOrNull { it.id == id } }
    rankDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { rankDialogTargetId = null },
            title = { Text("Alterar Patente — ${target.fullName}") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MilitaryRank.entries.forEach { rank ->
                        OutlinedButton(
                            onClick = {
                                onUpdateRank(target.id, rank)
                                rankDialogTargetId = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (rank.isCommandPriority) {
                                    "★ ${rank.code} — ${rank.fullName} (Prioridade)"
                                } else {
                                    "${rank.code} — ${rank.fullName}"
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { rankDialogTargetId = null }) { Text("Fechar") } }
        )
    }
}

@Composable
private fun AdminUserCard(
    user: UserProfile,
    deviceCount: Int,
    canManage: Boolean,
    canManageRank: Boolean,
    canDelete: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onSuspend: () -> Unit,
    onReactivate: () -> Unit,
    onChangeRole: () -> Unit,
    onChangeRank: () -> Unit,
    onViewDevices: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (user.rank.isCommandPriority) BrassGold.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(user.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (!user.fullName.equals(user.displayName, ignoreCase = true)) {
                        Text(user.fullName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Text("${user.email} • ${user.sector}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(user.status.label.substringBefore(" "), accountStatusColor(user.status))
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = when {
                        user.bond.requiresMilitaryRank && user.rank.isCommandPriority -> "★ ${user.rank.priorityBadgeLabel}"
                        user.bond.requiresMilitaryRank -> user.rank.shortTitle
                        else -> user.bond.label
                    },
                    color = if (user.bond.requiresMilitaryRank && user.rank.isCommandPriority) BrassGold else TechnicalCyan
                )
                StatusPill(user.role.label, MaterialTheme.colorScheme.primary)
                TextButton(onClick = onViewDevices) {
                    Icon(Icons.Filled.Devices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" $deviceCount disp.")
                }
                if (canManageRank) {
                    TextButton(onClick = onChangeRank) {
                        Icon(Icons.Filled.MilitaryTech, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Patente")
                    }
                }
            }

            if (canManage) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (user.status == AccountStatus.PENDENTE) {
                        Button(onClick = onApprove, modifier = Modifier.testTag("admin_approve_${user.id}")) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Aprovar")
                        }
                        OutlinedButton(onClick = onReject, modifier = Modifier.testTag("admin_reject_${user.id}")) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusCritical)
                            Text(" Rejeitar", color = StatusCritical)
                        }
                    }
                    if (user.status == AccountStatus.APROVADO) {
                        OutlinedButton(onClick = onChangeRole) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Perfil")
                        }
                        OutlinedButton(onClick = onSuspend) {
                            Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusCritical)
                            Text(" Suspender", color = StatusCritical)
                        }
                    }
                    if (user.status == AccountStatus.SUSPENSO || user.status == AccountStatus.REJEITADO) {
                        Button(onClick = onReactivate) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusResolved)
                            Text(" Reativar")
                        }
                    }
                    if (canDelete) {
                        OutlinedButton(
                            onClick = onDelete,
                            border = BorderStroke(1.dp, StatusCritical.copy(alpha = 0.7f)),
                            modifier = Modifier.testTag("admin_delete_${user.id}")
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusCritical)
                            Text(" Excluir", color = StatusCritical)
                        }
                    }
                }
            }
        }
    }
}
