package com.example.presentation.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.InlineErrorBanner
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.update.UpdateDownloadState
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateModeScreen(
    latestRelease: AppRelease?,
    downloadState: UpdateDownloadState,
    onCheckAgain: () -> Unit,
    onStartDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onRestartApp: () -> Unit,
    onExit: () -> Unit
) {
    val hasUpdate = AppUpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, latestRelease)
    val isMandatory = hasUpdate && latestRelease?.isMandatory == true

    BackHandler(enabled = !isMandatory, onBack = onExit)

    val activeStep = when (downloadState) {
        is UpdateDownloadState.Idle, is UpdateDownloadState.Checking, is UpdateDownloadState.Error -> 1
        is UpdateDownloadState.Downloading -> 1
        is UpdateDownloadState.ReadyToInstall -> 2
        is UpdateDownloadState.HandedOffToSystem -> 3
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Modo de Atualização", fontWeight = FontWeight.Bold)
                        Text(
                            text = "HELP DESK — 4º DSup",
                            style = MaterialTheme.typography.labelSmall,
                            color = TechnicalCyan
                        )
                    }
                },
                navigationIcon = {
                    if (!isMandatory) {
                        IconButton(onClick = onExit, modifier = Modifier.testTag("update_mode_back_button")) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Status Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    border = BorderStroke(
                        1.5.dp,
                        when {
                            downloadState is UpdateDownloadState.ReadyToInstall ||
                                downloadState is UpdateDownloadState.HandedOffToSystem -> StatusResolved.copy(alpha = 0.6f)
                            hasUpdate -> TechnicalCyan.copy(alpha = 0.6f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBadge(
                            icon = when {
                                downloadState is UpdateDownloadState.ReadyToInstall -> Icons.Filled.InstallMobile
                                downloadState is UpdateDownloadState.HandedOffToSystem -> Icons.Filled.RestartAlt
                                hasUpdate -> Icons.Filled.SystemUpdate
                                else -> Icons.Filled.CheckCircle
                            },
                            tint = if (hasUpdate) TechnicalCyan else StatusResolved,
                            containerSize = 72.dp,
                            iconSize = 36.dp,
                            shape = RoundedCornerShape(22.dp)
                        )

                        StatusPill(
                            text = when {
                                isMandatory -> "Atualização obrigatória"
                                downloadState is UpdateDownloadState.Downloading -> "Baixando pacote..."
                                downloadState is UpdateDownloadState.ReadyToInstall -> "Pronto para instalar"
                                downloadState is UpdateDownloadState.HandedOffToSystem -> "Finalize e reinicie"
                                hasUpdate -> "Nova versão disponível"
                                else -> "Atualizado"
                            },
                            color = when {
                                isMandatory -> BrassGold
                                downloadState is UpdateDownloadState.ReadyToInstall || !hasUpdate -> StatusResolved
                                downloadState is UpdateDownloadState.HandedOffToSystem -> StatusWaiting
                                else -> TechnicalCyan
                            }
                        )

                        Text(
                            text = when {
                                downloadState is UpdateDownloadState.ReadyToInstall ->
                                    "Pacote v${latestRelease?.versionName.orEmpty()} baixado!"
                                downloadState is UpdateDownloadState.HandedOffToSystem ->
                                    "Instale e reinicie o aplicativo"
                                hasUpdate ->
                                    "Atualização v${latestRelease?.versionName.orEmpty()} pronta"
                                else ->
                                    "Você já está na versão mais recente"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        // Versão Atual -> Nova Versão
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Instalada", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (hasUpdate && latestRelease != null) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = TechnicalCyan
                                    )
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("Nova versão", style = MaterialTheme.typography.labelSmall, color = TechnicalCyan)
                                        Text(
                                            text = "v${latestRelease.versionName} (#${latestRelease.versionCode})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                            fontWeight = FontWeight.Bold,
                                            color = TechnicalCyan
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (hasUpdate && latestRelease != null) {
                    // Indicador de 3 etapas: 1. Baixar -> 2. Instalar -> 3. Reiniciar
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            UpdateStepItem("1", "Baixar", activeStep >= 1, activeStep > 1, Modifier.weight(1f))
                            UpdateStepItem("2", "Instalar", activeStep >= 2, activeStep > 2, Modifier.weight(1f))
                            UpdateStepItem("3", "Reiniciar", activeStep >= 3, false, Modifier.weight(1f))
                        }
                    }

                    // Notas da versão e checksum de integridade
                    val checksum = latestRelease.sha256Checksum?.trim().orEmpty()
                    if (latestRelease.releaseNotes.isNotBlank() || checksum.isNotBlank()) {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (latestRelease.releaseNotes.isNotBlank()) {
                                    SectionHeader(
                                        title = "Novidades desta atualização",
                                        accentColor = BrassGold
                                    )
                                    Text(
                                        text = latestRelease.releaseNotes,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (checksum.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = StatusResolved.copy(alpha = 0.1f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.VerifiedUser,
                                                contentDescription = null,
                                                tint = StatusResolved,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "SHA-256: ${checksum.take(16).uppercase()}…",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                color = StatusResolved
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Estado dinâmico do processo
                when (downloadState) {
                    UpdateDownloadState.Checking -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Verificando atualizações no servidor...")
                        }
                    }

                    is UpdateDownloadState.Downloading -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val pctText = if (downloadState.progress >= 0f) {
                                    "${(downloadState.progress * 100).toInt()}%"
                                } else {
                                    "Baixando..."
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Baixando atualização...", fontWeight = FontWeight.Bold)
                                    Text(
                                        text = pctText,
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                        color = TechnicalCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (downloadState.progress >= 0f) {
                                    LinearProgressIndicator(
                                        progress = { downloadState.progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                }
                                Text(
                                    text = formatDownloadBytes(downloadState.downloadedBytes, downloadState.totalBytes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.ReadyToInstall -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = StatusResolved.copy(alpha = 0.12f)),
                            border = BorderStroke(1.dp, StatusResolved.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusResolved)
                                Column {
                                    Text(
                                        text = "Pacote validado com segurança",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = StatusResolved
                                    )
                                    Text(
                                        text = "${formatMb(downloadState.totalBytes)} • SHA-256 ${downloadState.sha256Short}…" +
                                            if (downloadState.checksumVerified) " (conferido)" else "",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onInstallUpdate,
                            colors = ButtonDefaults.buttonColors(containerColor = StatusResolved),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("update_mode_install_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Instalar atualização agora", fontWeight = FontWeight.Bold)
                        }
                    }

                    is UpdateDownloadState.HandedOffToSystem -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, StatusWaiting.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Finalize a instalação no Android",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "O download foi aberto uma única vez no navegador. Quando concluir, toque no arquivo baixado e confirme em \"Atualizar\". Depois abra o app ou toque em Reiniciar aplicativo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = onRestartApp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("update_mode_restart_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Reiniciar aplicativo", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onInstallUpdate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Abrir instalador novamente")
                        }
                    }

                    is UpdateDownloadState.Error -> {
                        InlineErrorBanner(message = downloadState.message)
                        if (hasUpdate) {
                            Button(
                                onClick = onInstallUpdate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Abrir download novamente")
                            }
                        }
                    }

                    UpdateDownloadState.Idle -> {
                        if (hasUpdate) {
                            Button(
                                onClick = onStartDownload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("update_mode_download_button"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Baixar e instalar atualização", fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "O arquivo é baixado uma única vez pelo navegador do Android para concluir a instalação com segurança.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedButton(
                                onClick = onCheckAgain,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("update_mode_check_again_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Verificar novas atualizações")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStepItem(
    number: String,
    label: String,
    active: Boolean,
    completed: Boolean,
    modifier: Modifier = Modifier
) {
    val badgeColor = when {
        completed -> StatusResolved
        active -> TechnicalCyan
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(badgeColor.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (completed) "✓" else number,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = badgeColor
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatDownloadBytes(downloaded: Long, total: Long): String {
    return if (total > 0L) {
        "${formatMb(downloaded)} de ${formatMb(total)}"
    } else {
        "${formatMb(downloaded)} baixados"
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.2f MB", mb)
}
