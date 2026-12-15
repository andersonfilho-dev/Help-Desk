package com.example.presentation.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.accountStatusColor
import com.example.domain.model.UserDevice
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@Composable
fun ProfileScreen(
    uiState: HelpDeskUiState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenReports: () -> Unit,
    onRevokeDevice: (String) -> Unit,
    onLogout: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val ownDevices = remember(uiState.userDevices, profile.id) {
        uiState.userDevices.filter { it.userId == profile.id }
    }
    var deviceToRevoke by remember { mutableStateOf<UserDevice?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Perfil e Dispositivos",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Identity Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (!profile.fullName.equals(profile.displayName, ignoreCase = true)) {
                                Text(
                                    text = "Nome completo: ${profile.fullName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(profile.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(profile.identityDetail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = when {
                                profile.bond.requiresMilitaryRank && profile.rank.isCommandPriority -> "★ ${profile.rank.priorityBadgeLabel}"
                                profile.bond.requiresMilitaryRank -> profile.rank.shortTitle
                                else -> profile.bond.label
                            },
                            color = if (profile.bond.requiresMilitaryRank && profile.rank.isCommandPriority) BrassGold else TechnicalCyan
                        )
                        StatusPill(profile.role.label, MaterialTheme.colorScheme.primary)
                        StatusPill(profile.status.label, accountStatusColor(profile.status))
                    }
                }
            }
        }

        // Authorized Module Shortcuts
        if (RbacPolicy.canAccessAdminPanel(profile) || RbacPolicy.canViewReports(profile)) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Módulos Autorizados", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (RbacPolicy.canAccessAdminPanel(profile)) {
                            OutlinedButton(
                                onClick = onOpenAdmin,
                                modifier = Modifier.fillMaxWidth().testTag("profile_admin_button")
                            ) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Painel Administrativo e Auditoria")
                            }
                        }
                        if (RbacPolicy.canViewReports(profile)) {
                            OutlinedButton(
                                onClick = onOpenReports,
                                modifier = Modifier.fillMaxWidth().testTag("profile_reports_button")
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

        // Theme preference
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.DarkMode, contentDescription = null)
                        Column {
                            Text("Modo Escuro Institucional", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Paleta azul-marinho de alto contraste", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Card(shape = RoundedCornerShape(16.dp)) {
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
                Text("Encerrar Sessão")
            }
        }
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
