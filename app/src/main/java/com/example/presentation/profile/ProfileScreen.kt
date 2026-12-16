package com.example.presentation.profile

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.accountStatusColor
import com.example.domain.model.UserDevice
import com.example.domain.model.UserProfile
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyElevated
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@Composable
fun ProfileScreen(
    uiState: HelpDeskUiState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleRememberUser: (Boolean) -> Unit = {},
    onOpenMyEquipment: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenReports: () -> Unit,
    onEnterUpdateMode: () -> Unit,
    onCheckAppUpdate: () -> Unit,
    onUpdateProfile: (fullName: String, warName: String, sector: String, onSuccess: () -> Unit) -> Unit,
    onChangePassword: (newPassword: String, onSuccess: () -> Unit) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onLogout: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val context = LocalContext.current
    val ownDevices = remember(uiState.userDevices, profile.id) {
        uiState.userDevices.filter { it.userId == profile.id }
    }
    val activeDevicesCount = remember(ownDevices) { ownDevices.count { !it.isRevoked }.coerceAtLeast(1) }
    val ownOpenTickets = remember(uiState.tickets, profile.id) {
        uiState.tickets.count { it.requesterId == profile.id && !it.status.isClosedOrDone }
    }
    val ownResolvedTickets = remember(uiState.tickets, profile.id) {
        uiState.tickets.count { it.requesterId == profile.id && it.status.isClosedOrDone }
    }

    var deviceToRevoke by remember { mutableStateOf<UserDevice?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("profile_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Identity Banner
        item {
            ProfileHeroCard(
                profile = profile,
                onEditClick = { showEditSheet = true }
            )
        }

        // Personal Operational Summary Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProfileStatChip(
                    label = "Meus Abertos",
                    value = ownOpenTickets.toString(),
                    icon = Icons.Filled.ConfirmationNumber,
                    accent = TechnicalCyan,
                    modifier = Modifier.weight(1f)
                )
                ProfileStatChip(
                    label = "Concluídos",
                    value = ownResolvedTickets.toString(),
                    icon = Icons.Filled.CheckCircle,
                    accent = StatusResolved,
                    modifier = Modifier.weight(1f)
                )
                ProfileStatChip(
                    label = "Aparelhos",
                    value = activeDevicesCount.toString(),
                    icon = Icons.Filled.Devices,
                    accent = BrassGold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Structured Editable Information Card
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
                        title = "Dados Cadastrais",
                        accentColor = TechnicalCyan,
                        trailingContent = {
                            FilledTonalButton(
                                onClick = { showEditSheet = true },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("profile_edit_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Editar", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    )

                    ProfileInfoRow(
                        icon = Icons.Filled.Badge,
                        label = if (profile.bond.requiresMilitaryRank) "Nome de guerra" else "Identificação",
                        value = profile.warName.ifBlank { profile.displayName }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    ProfileInfoRow(
                        icon = Icons.Filled.Person,
                        label = "Nome completo",
                        value = profile.fullName
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    ProfileInfoRow(
                        icon = Icons.Filled.MilitaryTech,
                        label = if (profile.bond.requiresMilitaryRank) "Posto / Graduação" else "Vínculo funcional",
                        value = if (profile.bond.requiresMilitaryRank) {
                            "${profile.rank.fullName} (${profile.rank.shortTitle})"
                        } else {
                            profile.bond.label
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    ProfileInfoRow(
                        icon = Icons.Filled.Business,
                        label = "Setor / Seção",
                        value = profile.sector
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    ProfileInfoRow(
                        icon = Icons.Filled.Email,
                        label = "E-mail institucional",
                        value = profile.email
                    )
                }
            }
        }

        // My Equipment & Security / Preferences Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Conta, Equipamentos e Segurança",
                        accentColor = BrassGold
                    )

                    OutlinedButton(
                        onClick = onOpenMyEquipment,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("profile_my_equipment_button")
                    ) {
                        Icon(Icons.Filled.Computer, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Meus Equipamentos")
                    }

                    OutlinedButton(
                        onClick = { showChangePasswordDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("profile_change_password_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Alterar senha")
                    }

                    OutlinedButton(
                        onClick = {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                            } else {
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("profile_notifications_settings_button")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Preferências de notificações")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showTermsDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("profile_terms_button")
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Termos", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showPrivacyDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("profile_privacy_button")
                        ) {
                            Icon(Icons.Filled.Policy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Privacidade", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Authorized Module Shortcuts
        if (RbacPolicy.canAccessAdminPanel(profile) || RbacPolicy.canViewReports(profile)) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Módulos Autorizados", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (RbacPolicy.canAccessAdminPanel(profile)) {
                            OutlinedButton(
                                onClick = onOpenAdmin,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("profile_admin_button")
                            ) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Painel Administrativo e Auditoria")
                            }
                        }
                        if (RbacPolicy.canViewReports(profile)) {
                            OutlinedButton(
                                onClick = onOpenReports,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("profile_reports_button")
                            ) {
                                Icon(Icons.Filled.Assessment, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Relatórios Gerenciais (PDF / CSV)")
                            }
                        }
                    }
                }
            }
        }

        // Remember user / persistent session preference
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (uiState.rememberUser) StatusResolved.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconBadge(
                            icon = Icons.Filled.VerifiedUser,
                            tint = if (uiState.rememberUser) StatusResolved else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerSize = 38.dp,
                            iconSize = 20.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Lembrar usuário",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                StatusPill(
                                    text = if (uiState.rememberUser) "Ativo" else "Desativado",
                                    color = if (uiState.rememberUser) StatusResolved else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (uiState.rememberUser) {
                                    "Mantém sua conta conectada e renova a sessão automaticamente neste aparelho."
                                } else {
                                    "Sessão temporária — ao fechar o aplicativo será necessário entrar novamente."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.rememberUser,
                        onCheckedChange = onToggleRememberUser,
                        modifier = Modifier.testTag("profile_remember_user_switch")
                    )
                }
            }
        }

        // Theme preference
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconBadge(
                            icon = Icons.Filled.DarkMode,
                            tint = TechnicalCyan,
                            containerSize = 38.dp,
                            iconSize = 20.dp
                        )
                        Column {
                            Text("Modo Escuro Institucional", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Paleta azul-marinho de alto contraste",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = uiState.darkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        modifier = Modifier.testTag("dark_theme_switch")
                    )
                }
            }
        }

        // App Updates Card
        item {
            val latest = uiState.latestRelease
            val hasUpdate = uiState.hasAvailableUpdate && latest != null
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (hasUpdate) BrassGold.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                )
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = if (hasUpdate) BrassGold else TechnicalCyan
                            )
                            Column {
                                Text(
                                    text = "Atualizações do Aplicativo",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Versão instalada: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        StatusPill(
                            text = if (hasUpdate) "v${latest.versionName}" else "Atualizado",
                            color = if (hasUpdate) BrassGold else StatusResolved
                        )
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
                                .testTag("profile_enter_update_mode_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasUpdate) "Atualizar agora" else "Modo de Atualização")
                        }
                        OutlinedButton(
                            onClick = onCheckAppUpdate,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("profile_check_update_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Verificar atualização", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Linked devices
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Dispositivos Vinculados (${ownDevices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (ownDevices.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Este aparelho está registrado automaticamente na sessão atual.", style = MaterialTheme.typography.bodySmall)
                        uiState.deviceMetadata?.let { meta ->
                            Text(
                                text = "${meta.manufacturer} ${meta.model} • Android ${meta.androidVersion} (API ${meta.apiLevel})",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(meta.installationUuid, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                        }
                    }
                }
            }
        } else {
            items(ownDevices, key = { it.id }) { dev ->
                val isCurrent = dev.installationUuid == uiState.deviceMetadata?.installationUuid
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${dev.manufacturer} ${dev.model}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            StatusPill(
                                text = when {
                                    dev.isRevoked -> "Revogado"
                                    isCurrent -> "Este aparelho"
                                    else -> "Ativo"
                                },
                                color = if (dev.isRevoked) StatusCritical else StatusResolved
                            )
                        }
                        Text("Android ${dev.androidVersion} (API ${dev.apiLevel}) • App v${dev.appVersion}", style = MaterialTheme.typography.bodySmall)
                        Text("UUID: ${dev.installationUuid}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                        if (!dev.isRevoked) {
                            TextButton(onClick = { deviceToRevoke = dev }) {
                                Text("Revogar este dispositivo", color = StatusCritical)
                            }
                        }
                    }
                }
            }
        }

        // Privacy note & Logout
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusResolved)
                Text(
                    text = "Sessão protegida com criptografia Android Keystore (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(containerColor = StatusCritical),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("profile_logout_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Encerrar Sessão", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showEditSheet) {
        EditProfileSheet(
            profile = profile,
            sectors = uiState.sectors,
            isSaving = uiState.isLoading,
            onDismiss = { showEditSheet = false },
            onSave = { fullName, warName, sector ->
                onUpdateProfile(fullName, warName, sector) {
                    showEditSheet = false
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            isLoading = uiState.isLoading,
            onDismiss = { showChangePasswordDialog = false },
            onSubmit = { newPassword ->
                onChangePassword(newPassword) {
                    showChangePasswordDialog = false
                }
            }
        )
    }

    if (showTermsDialog) {
        InstitutionalPolicyDialog(
            title = "Termos de Uso",
            content = InstitutionalLegalTexts.TERMS_OF_USE,
            onDismiss = { showTermsDialog = false }
        )
    }

    if (showPrivacyDialog) {
        InstitutionalPolicyDialog(
            title = "Política de Privacidade",
            content = InstitutionalLegalTexts.PRIVACY_POLICY,
            onDismiss = { showPrivacyDialog = false }
        )
    }

    deviceToRevoke?.let { dev ->
        AlertDialog(
            onDismissRequest = { deviceToRevoke = null },
            title = { Text("Revogar Dispositivo?") },
            text = { Text("Deseja revogar o dispositivo ${dev.manufacturer} ${dev.model} da sua conta?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRevokeDevice(dev.id)
                        deviceToRevoke = null
                    }
                ) { Text("Revogar") }
            },
            dismissButton = { TextButton(onClick = { deviceToRevoke = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

@Composable
private fun ProfileHeroCard(
    profile: UserProfile,
    onEditClick: () -> Unit
) {
    val isCommand = profile.bond.requiresMilitaryRank && profile.rank.isCommandPriority
    val accent = if (isCommand) BrassGold else TechnicalCyan
    val initials = remember(profile.warName, profile.fullName) {
        val source = profile.warName.ifBlank { profile.fullName }.trim()
        val parts = source.split(" ").filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
            source.length >= 2 -> source.take(2).uppercase()
            else -> "4D"
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(NavyHeroTop, NavyHeroBottom, NavyElevated)
                    )
                )
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width * 0.90f, size.height * 0.14f),
                            radius = size.width * 0.45f
                        ),
                        radius = size.width * 0.45f,
                        center = Offset(size.width * 0.90f, size.height * 0.14f)
                    )
                }
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.18f),
                        border = BorderStroke(1.8.dp, accent.copy(alpha = 0.72f)),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "HELP DESK — 4º DSup",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = profile.displayName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = profile.sector,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(
                            text = when {
                                isCommand -> "★ ${profile.rank.priorityBadgeLabel}"
                                profile.bond.requiresMilitaryRank -> profile.rank.shortTitle
                                else -> profile.bond.label
                            },
                            color = accent
                        )
                        StatusPill(profile.role.label, TechnicalCyan)
                        StatusPill(profile.status.label.substringBefore(" "), accountStatusColor(profile.status))
                    }
                }

                Surface(
                    onClick = onEditClick,
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_hero_edit_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Editar minhas informações",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatChip(
    label: String,
    value: String,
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
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(
            icon = icon,
            tint = TechnicalCyan,
            containerSize = 34.dp,
            iconSize = 18.dp,
            shape = RoundedCornerShape(10.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
