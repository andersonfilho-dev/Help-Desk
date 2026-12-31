package com.example.presentation.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.SectorOption
import com.example.presentation.AdminApkVerifyState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@Composable
fun AdminCatalogTab(
    sectors: List<SectorOption>,
    ranks: List<RankCatalogItem>,
    latestRelease: AppRelease?,
    pendingDraftRelease: AppRelease? = null,
    adminApkVerifyState: AdminApkVerifyState = AdminApkVerifyState.Idle,
    isLoading: Boolean,
    onAddSector: (String) -> Unit,
    onToggleSector: (SectorOption) -> Unit,
    onDeleteSector: (SectorOption) -> Unit,
    onToggleRankActive: (RankCatalogItem) -> Unit,
    onVerifyApkUrl: (String, (String) -> Unit) -> Unit = { _, _ -> },
    onClearApkVerify: () -> Unit = {},
    onPublishAppRelease: (
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        sha256Checksum: String?,
        publishImmediately: Boolean,
        onSuccess: () -> Unit
    ) -> Unit
) {
    var newSectorName by remember { mutableStateOf("") }
    var showPublishForm by remember { mutableStateOf(false) }
    val suggestedNextBuild = remember(latestRelease) {
        maxOf(latestRelease?.versionCode ?: BuildConfig.VERSION_CODE, BuildConfig.VERSION_CODE) + 1
    }
    var versionCodeText by remember(suggestedNextBuild) { mutableStateOf(suggestedNextBuild.toString()) }
    var versionNameText by remember(suggestedNextBuild) { mutableStateOf("1.$suggestedNextBuild") }
    var downloadUrlText by remember { mutableStateOf("") }
    var sha256ChecksumText by remember { mutableStateOf("") }
    var releaseNotesText by remember { mutableStateOf("") }
    var isMandatory by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Publicar Atualização do App (Upload direto ou Link HTTPS)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.55f))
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = BrassGold)
                            Column {
                                Text(
                                    text = "Atualizações do Aplicativo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = latestRelease?.let {
                                        "Última no servidor: v${it.versionName} (build ${it.versionCode})"
                                    } ?: "App atual: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showPublishForm = !showPublishForm },
                            modifier = Modifier.testTag("admin_toggle_publish_release_button")
                        ) {
                            Text(if (showPublishForm) "Fechar" else "Publicar")
                        }
                    }

                    if (pendingDraftRelease != null && !pendingDraftRelease.isPublished) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BrassGold.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Versão em rascunho: v${pendingDraftRelease.versionName} (build ${pendingDraftRelease.versionCode})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (pendingDraftRelease.isMandatory) {
                                        "Marcada como obrigatória. Ainda não visível para os usuários."
                                    } else {
                                        "Atualização opcional. Ainda não visível para os usuários."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        onPublishAppRelease(
                                            pendingDraftRelease.versionCode,
                                            pendingDraftRelease.versionName,
                                            pendingDraftRelease.downloadUrl,
                                            pendingDraftRelease.releaseNotes,
                                            pendingDraftRelease.isMandatory,
                                            pendingDraftRelease.sha256Checksum,
                                            true
                                        ) {}
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("admin_publish_draft_button")
                                ) {
                                    Icon(Icons.Filled.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Publicar Rascunho e Notificar Todos")
                                }
                            }
                        }
                    }

                    if (showPublishForm) {
                        Text(
                            text = "Releases geradas pelo GitHub Actions entram automaticamente em rascunho acima. Para envio manual, cole o link HTTPS do APK e toque em verificar para preencher o SHA-256.",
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
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_release_code_input")
                            )
                            OutlinedTextField(
                                value = versionNameText,
                                onValueChange = { versionNameText = it.take(24) },
                                label = { Text("Versão (ex.: 2.1)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("admin_release_name_input")
                            )
                        }
                        OutlinedTextField(
                            value = downloadUrlText,
                            onValueChange = {
                                downloadUrlText = it.take(500)
                                if (adminApkVerifyState != AdminApkVerifyState.Idle) {
                                    onClearApkVerify()
                                }
                            },
                            label = { Text("Link HTTPS do APK *") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            isError = downloadUrlText.isNotBlank() && !AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_release_url_input")
                        )
                        OutlinedButton(
                            onClick = {
                                onVerifyApkUrl(downloadUrlText.trim()) { computedSha ->
                                    sha256ChecksumText = computedSha
                                }
                            },
                            enabled = AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText) &&
                                adminApkVerifyState !is AdminApkVerifyState.Checking &&
                                !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_verify_apk_button")
                        ) {
                            Text(
                                when (adminApkVerifyState) {
                                    is AdminApkVerifyState.Checking -> "Verificando APK e calculando SHA-256..."
                                    is AdminApkVerifyState.Verified -> "Reverificar link e SHA-256"
                                    else -> "Verificar Link & Calcular SHA-256"
                                }
                            )
                        }
                        when (val verify = adminApkVerifyState) {
                            is AdminApkVerifyState.Verified -> {
                                val sizeMb = String.format(java.util.Locale.US, "%.1f", verify.sizeBytes / (1024f * 1024f))
                                Text(
                                    text = "APK válido confirmado ($sizeMb MB) · SHA-256 preenchido automaticamente.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusResolved
                                )
                            }
                            is AdminApkVerifyState.Error -> {
                                Text(
                                    text = verify.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusCritical
                                )
                            }
                            else -> Unit
                        }
                        val cleanSha = sha256ChecksumText.trim()
                        val shaValid = cleanSha.isEmpty() || (cleanSha.length == 64 && cleanSha.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
                        OutlinedTextField(
                            value = sha256ChecksumText,
                            onValueChange = { sha256ChecksumText = it.filter { ch -> !ch.isWhitespace() }.take(64) },
                            label = { Text("SHA-256 do APK (automático ou manual)") },
                            placeholder = { Text("64 caracteres hexadecimais") },
                            singleLine = true,
                            isError = !shaValid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_release_sha256_input")
                        )
                        OutlinedTextField(
                            value = releaseNotesText,
                            onValueChange = { releaseNotesText = it.take(400) },
                            label = { Text("Novidades da versão") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_release_notes_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Exigir atualização obrigatória", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = isMandatory,
                                onCheckedChange = { isMandatory = it }
                            )
                        }
                        val parsedCode = versionCodeText.toIntOrNull() ?: 0
                        val canPublish = !isLoading &&
                            parsedCode > 0 &&
                            versionNameText.trim().isNotEmpty() &&
                            AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText) &&
                            shaValid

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
                                    downloadUrlText = ""
                                    sha256ChecksumText = ""
                                    releaseNotesText = ""
                                    isMandatory = false
                                    showPublishForm = false
                                }
                            },
                            enabled = canPublish,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_publish_release_button")
                        ) {
                            Icon(Icons.Filled.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Publicar e Notificar Todos")
                        }

                        OutlinedButton(
                            onClick = {
                                onPublishAppRelease(
                                    parsedCode,
                                    versionNameText.trim(),
                                    downloadUrlText.trim(),
                                    releaseNotesText.trim(),
                                    isMandatory,
                                    cleanSha.lowercase().ifBlank { null },
                                    false
                                ) {
                                    downloadUrlText = ""
                                    sha256ChecksumText = ""
                                    releaseNotesText = ""
                                    isMandatory = false
                                    showPublishForm = false
                                }
                            },
                            enabled = canPublish,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_stage_release_button")
                        ) {
                            Text("Salvar Rascunho (Decidir Depois)")
                        }
                    }
                }
            }
        }

        // --- GESTÃO DE SETORES ---
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Setores Institucionais",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newSectorName,
                            onValueChange = { newSectorName = it.take(60) },
                            label = { Text("Nome do Setor") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_new_sector_input")
                        )
                        Button(
                            onClick = {
                                if (newSectorName.isNotBlank()) {
                                    onAddSector(newSectorName.trim())
                                    newSectorName = ""
                                }
                            },
                            enabled = newSectorName.isNotBlank() && !isLoading,
                            modifier = Modifier.testTag("admin_add_sector_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Adicionar")
                        }
                    }

                    sectors.forEach { sector ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sector.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (sector.isActive) "Ativo" else "Inativo",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sector.isActive) StatusResolved else StatusCritical
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(
                                        onClick = { onToggleSector(sector) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("admin_toggle_sector_${sector.id}")
                                    ) {
                                        Text(if (sector.isActive) "Desativar" else "Ativar")
                                    }
                                    IconButton(
                                        onClick = { onDeleteSector(sector) },
                                        modifier = Modifier.testTag("admin_delete_sector_${sector.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Excluir setor",
                                            tint = StatusCritical
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- CATÁLOGO DE POSTOS E GRADUAÇÕES ---
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        Text(
                            text = "Postos e Graduações Militares",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(Icons.Filled.MilitaryTech, contentDescription = null, tint = BrassGold)
                    }
                    Text(
                        text = "Ative ou desative patentes disponíveis no cadastro e seleção de usuários.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ranks.forEach { rank ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = if (rank.isActive) BrassGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "${rank.code} — ${rank.label}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Nível ${rank.rankLevel} · ${if (rank.isActive) "Ativo" else "Inativo"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onToggleRankActive(rank) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("admin_toggle_rank_${rank.code}")
                                ) {
                                    Text(if (rank.isActive) "Desativar" else "Ativar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
