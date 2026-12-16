package com.example.presentation.admin

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.theme.StatusResolved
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
    ) -> Unit,
    onUploadAndPublishAppRelease: (
        fileName: String,
        bytes: ByteArray,
        versionCode: Int,
        versionName: String,
        releaseNotes: String,
        isMandatory: Boolean,
        onSuccess: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _ -> }
) {
    val context = LocalContext.current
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

    var selectedApkName by remember { mutableStateOf<String?>(null) }
    var selectedApkBytes by remember { mutableStateOf<ByteArray?>(null) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                var name = "helpdesk_update.apk"
                cursor?.use {
                    val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && it.moveToFirst()) {
                        name = it.getString(nameIndex) ?: "helpdesk_update.apk"
                    }
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: emptyArray<Byte>().toByteArray()
                selectedApkName = name
                selectedApkBytes = bytes
                downloadUrlText = "storage://app-releases/$name"
            }
        }
    }

    val militaryRanks = remember(ranks) {
        ranks.filter { it.toMilitaryRank().isMilitary }
    }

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

                    if (showPublishForm) {
                        Text(
                            text = "Selecione o arquivo .apk do seu aparelho para envio automático ao Supabase Storage ou cole o link HTTPS externo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { apkPicker.launch("*/*") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_select_apk_button")
                            ) {
                                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(selectedApkName ?: "Selecionar .apk", maxLines = 1)
                            }
                            if (selectedApkBytes != null) {
                                StatusPill("Pronto", StatusResolved)
                            }
                        }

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
                                label = { Text("Versão (ex.: 2.0)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("admin_release_name_input")
                            )
                        }
                        OutlinedTextField(
                            value = downloadUrlText,
                            onValueChange = { downloadUrlText = it.take(500) },
                            label = { Text("Link ou Caminho do APK") },
                            placeholder = { Text("https://... ou selecione o arquivo acima") },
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
                            (selectedApkBytes != null || AppUpdatePolicy.isSafeDownloadUrl(downloadUrlText))

                        Button(
                            onClick = {
                                if (selectedApkBytes != null && selectedApkName != null) {
                                    onUploadAndPublishAppRelease(
                                        selectedApkName!!,
                                        selectedApkBytes!!,
                                        parsedCode,
                                        versionNameText.trim(),
                                        releaseNotesText.trim(),
                                        isMandatory
                                    ) {
                                        selectedApkName = null
                                        selectedApkBytes = null
                                        downloadUrlText = ""
                                        releaseNotesText = ""
                                        isMandatory = false
                                        showPublishForm = false
                                    }
                                } else {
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
