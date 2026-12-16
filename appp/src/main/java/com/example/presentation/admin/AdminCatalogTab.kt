package com.example.presentation.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import com.example.core.designsystem.StatusPill
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.SectorOption
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.TechnicalCyan

@Composable
fun AdminCatalogTab(
    sectors: List<SectorOption>,
    ranks: List<RankCatalogItem>,
    latestRelease: AppRelease?,
    isLoading: Boolean,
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
    var releaseNotesText by remember { mutableStateOf("") }
    var isMandatory by remember { mutableStateOf(false) }

    val militaryRanks = remember(ranks) {
        ranks.filter { it.toMilitaryRank().isMilitary }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Publicar Atualização do App (OTA / GitHub Release)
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

                    if (showPublishForm) {
                        Text(
                            text = "Cole o link HTTPS do APK gerado no GitHub Releases para notificar todos os aparelhos imediatamente.",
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
                                label = { Text("Versão (ex.: 1.2)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("admin_release_name_input")
                            )
                        }
                        OutlinedTextField(
                            value = downloadUrlText,
                            onValueChange = { downloadUrlText = it.take(500) },
                            label = { Text("Link HTTPS do APK") },
                            placeholder = { Text("https://github.com/.../releases/download/.../app.apk") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_release_url_input")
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
                            AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText)
                        Button(
                            onClick = {
                                onPublishAppRelease(
                                    parsedCode,
                                    versionNameText.trim(),
                                    downloadUrlText.trim(),
                                    releaseNotesText.trim(),
                                    isMandatory
                                ) {
                                    downloadUrlText = ""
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
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Setores cadastrados (${sectors.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Os setores ativos aparecem automaticamente na tela de criação de conta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newSectorName,
                            onValueChange = { newSectorName = it.take(80) },
                            label = { Text("Novo setor ou seção") },
                            placeholder = { Text("Ex.: Seção de Transporte") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_new_sector_input")
                        )
                        Button(
                            onClick = {
                                onAddSector(newSectorName)
                                newSectorName = ""
                            },
                            enabled = newSectorName.trim().length >= 2,
                            modifier = Modifier.testTag("admin_add_sector_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Criar")
                        }
                    }
                }
            }
        }

        items(sectors, key = { "sector_${it.id}" }) { sector ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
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
                            text = if (sector.isActive) "Visível no cadastro" else "Oculto no cadastro",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = sector.isActive,
                            onCheckedChange = { onToggleSector(sector) }
                        )
                        IconButton(onClick = { onDeleteSector(sector) }) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remover setor",
                                tint = StatusCritical
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.MilitaryTech, contentDescription = null, tint = TechnicalCyan)
                Column {
                    Text(
                        text = "Postos e Graduações no Cadastro",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Ative ou oculte patentes exibidas no seletor da tela de cadastro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(militaryRanks, key = { "rank_${it.code}" }) { item ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (item.isCommandPriority) BrassGold.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isCommandPriority) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = BrassGold,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${item.category} • ${item.shortTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (item.isCommandPriority) item.toMilitaryRank().priorityBadgeLabel else item.code,
                            color = if (item.isCommandPriority) BrassGold else TechnicalCyan
                        )
                        Switch(
                            checked = item.isActive,
                            onCheckedChange = { onToggleRankActive(item) }
                        )
                    }
                }
            }
        }
    }
}
