package com.example.presentation.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.ClearableSearchField
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.InstitutionalHeaderBand
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.assetStatusColor
import com.example.core.format.DateFormatters
import com.example.domain.model.Asset
import com.example.domain.model.AssetCondition
import com.example.domain.model.AssetStatus
import com.example.domain.model.AssetType
import com.example.domain.model.MaintenanceStatus
import com.example.domain.model.MaintenanceType
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@Composable
fun InventoryScreen(
    uiState: HelpDeskUiState,
    onCreateAsset: (
        String, String, AssetType, String, String, String?, String, String,
        AssetCondition, AssetStatus, String?, String, () -> Unit
    ) -> Unit,
    onUpdateAssetStatus: (String, AssetStatus, AssetCondition) -> Unit,
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val canManage = RbacPolicy.canManageInventory(profile)
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<AssetType?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedAssetId by remember { mutableStateOf<String?>(null) }

    val filtered = remember(uiState.assets, query, selectedType) {
        uiState.assets.filter { a ->
            val qMatch = query.isBlank() ||
                a.patrimonyCode.contains(query, ignoreCase = true) ||
                a.identification.contains(query, ignoreCase = true) ||
                a.location.contains(query, ignoreCase = true) ||
                a.manufacturer.contains(query, ignoreCase = true)
            val tMatch = selectedType == null || a.type == selectedType
            qMatch && tMatch
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            if (canManage) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("create_asset_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_create_asset))
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InstitutionalHeaderBand(
                    title = "Inventário Patrimonial",
                    subtitle = "Controle de ativos, equipamentos e manutenções STI",
                    badgeText = "PARQUE DE TI • 4º DSup",
                    badgeColor = BrassGold,
                    trailingContent = {
                        StatusPill(
                            text = "${filtered.size}",
                            color = TechnicalCyan,
                            monospace = true
                        )
                    }
                )
                ClearableSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Buscar patrimônio, identificação, fabricante ou setor...",
                    modifier = Modifier.testTag("inventory_search_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text("Todos (${uiState.assets.size})") }
                    )
                    AssetType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = if (selectedType == type) null else type },
                            label = { Text(type.label) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    title = "Nenhum equipamento cadastrado",
                    subtitle = "Cadastre desktops, notebooks, impressoras e ativos de rede do 4º DSup.",
                    actionLabel = if (canManage) "Cadastrar Equipamento" else null,
                    onAction = if (canManage) ({ showCreateDialog = true }) else null
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { asset ->
                        AssetCard(asset = asset, onClick = { selectedAssetId = asset.id })
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateAssetDialog(
            isLoading = uiState.isLoading,
            onDismiss = { showCreateDialog = false },
            onSubmit = { pat, id, type, mfg, mod, serial, loc, resp, cond, status, war, notes ->
                onCreateAsset(pat, id, type, mfg, mod, serial, loc, resp, cond, status, war, notes) {
                    showCreateDialog = false
                }
            }
        )
    }

    val selectedAsset = selectedAssetId?.let { id -> uiState.assets.firstOrNull { it.id == id } }
    selectedAsset?.let { asset ->
        val history = uiState.maintenanceRecords.filter { it.assetId == asset.id }
        AssetDetailDialog(
            asset = asset,
            maintenanceHistory = history,
            canManage = canManage,
            onUpdateStatus = onUpdateAssetStatus,
            onCreateMaintenance = onCreateMaintenance,
            onDismiss = { selectedAssetId = null }
        )
    }
}

@Composable
private fun AssetCard(asset: Asset, onClick: () -> Unit) {
    val statusColor = assetStatusColor(asset.status)
    AccentStatusCard(
        accentColor = statusColor,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBadge(
                    icon = Icons.Filled.Computer,
                    tint = TechnicalCyan,
                    containerSize = 30.dp,
                    iconSize = 16.dp,
                    shape = RoundedCornerShape(9.dp)
                )
                Text(
                    text = asset.patrimonyCode,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            StatusPill(asset.status.apiValue, statusColor)
        }
        Text(asset.identification, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = "${asset.type.label} • ${asset.manufacturer} ${asset.model}".trim(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Local: ${asset.location} • Resp.: ${asset.responsibleName.ifBlank { "Não definido" }} • Estado: ${asset.conditionState.apiValue}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateAssetDialog(
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, AssetType, String, String, String?, String, String, AssetCondition, AssetStatus, String?, String) -> Unit
) {
    var patrimony by remember { mutableStateOf("") }
    var identification by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AssetType.DESKTOP) }
    var manufacturer by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var serial by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var responsible by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf(AssetCondition.BOM) }
    var status by remember { mutableStateOf(AssetStatus.ATIVO) }
    var warranty by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var typeExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cadastrar Equipamento") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = patrimony, onValueChange = { patrimony = it }, label = { Text("Nº Patrimônio *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = identification, onValueChange = { identification = it }, label = { Text("Identificação / Hostname *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = typeExpanded, onExpandedChange = { typeExpanded = it }) {
                    OutlinedTextField(
                        value = type.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Tipo") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                        AssetType.entries.forEach { t ->
                            DropdownMenuItem(text = { Text(t.label) }, onClick = { type = t; typeExpanded = false })
                        }
                    }
                }
                OutlinedTextField(value = manufacturer, onValueChange = { manufacturer = it }, label = { Text("Fabricante") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Modelo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = serial, onValueChange = { serial = it }, label = { Text("Nº de Série (se autorizado)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Localização / Setor *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = responsible, onValueChange = { responsible = it }, label = { Text("Responsável") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = warranty, onValueChange = { warranty = it }, label = { Text("Garantia (ex: 2027-12)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Observações") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(patrimony, identification, type, manufacturer, model, serial, location, responsible, condition, status, warranty, notes)
                },
                enabled = !isLoading && patrimony.isNotBlank() && identification.isNotBlank() && location.isNotBlank()
            ) {
                Text("Salvar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun AssetDetailDialog(
    asset: Asset,
    maintenanceHistory: List<com.example.domain.model.MaintenanceRecord>,
    canManage: Boolean,
    onUpdateStatus: (String, AssetStatus, AssetCondition) -> Unit,
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var showMaintForm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(asset.patrimonyCode, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                Text(asset.identification, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(asset.status.apiValue, assetStatusColor(asset.status))
                Text("Tipo: ${asset.type.label}", style = MaterialTheme.typography.bodySmall)
                Text("Fabricante / Modelo: ${asset.manufacturer} ${asset.model}", style = MaterialTheme.typography.bodySmall)
                Text("Localização: ${asset.location}", style = MaterialTheme.typography.bodySmall)
                Text("Responsável: ${asset.responsibleName.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                Text("Conservação: ${asset.conditionState.apiValue}", style = MaterialTheme.typography.bodySmall)
                if (!asset.warrantyUntil.isNullOrBlank()) {
                    Text("Garantia: ${asset.warrantyUntil}", style = MaterialTheme.typography.bodySmall)
                }

                if (canManage) {
                    Text("Alterar Situação", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssetStatus.entries.forEach { st ->
                            FilterChip(
                                selected = asset.status == st,
                                onClick = { onUpdateStatus(asset.id, st, asset.conditionState) },
                                label = { Text(st.apiValue) }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showMaintForm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Registrar Manutenção")
                    }
                }

                Text(
                    text = "Histórico de Manutenções (${maintenanceHistory.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (maintenanceHistory.isEmpty()) {
                    Text("Nenhuma manutenção registrada para este equipamento.", style = MaterialTheme.typography.bodySmall)
                } else {
                    maintenanceHistory.forEach { rec ->
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("${rec.type.apiValue} • ${rec.status.apiValue}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(rec.description, style = MaterialTheme.typography.bodySmall)
                                Text("Técnico: ${rec.technicianName}", style = MaterialTheme.typography.labelSmall)
                                if (rec.partsUsed.isNotBlank()) Text("Peças: ${rec.partsUsed}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )

    if (showMaintForm) {
        RegisterMaintenanceDialog(
            asset = asset,
            onDismiss = { showMaintForm = false },
            onSubmit = { type, desc, st, parts, obs, res ->
                onCreateMaintenance(asset, type, desc, st, parts, obs, res) {
                    showMaintForm = false
                }
            }
        )
    }
}

@Composable
fun RegisterMaintenanceDialog(
    asset: Asset,
    onDismiss: () -> Unit,
    onSubmit: (MaintenanceType, String, MaintenanceStatus, String, String, String) -> Unit
) {
    var type by remember { mutableStateOf(MaintenanceType.CORRETIVA) }
    var status by remember { mutableStateOf(MaintenanceStatus.CONCLUIDA) }
    var description by remember { mutableStateOf("") }
    var parts by remember { mutableStateOf("") }
    var observations by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manutenção — ${asset.patrimonyCode}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MaintenanceType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.apiValue) })
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MaintenanceStatus.entries.forEach { s ->
                        FilterChip(selected = status == s, onClick = { status = s }, label = { Text(s.apiValue) })
                    }
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Descrição da intervenção *") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = parts, onValueChange = { parts = it }, label = { Text("Peças utilizadas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = result, onValueChange = { result = it }, label = { Text("Resultado") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = observations, onValueChange = { observations = it }, label = { Text("Observações") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(type, description, status, parts, observations, result) },
                enabled = description.trim().length >= 5
            ) { Text("Registrar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceListScreen(
    uiState: HelpDeskUiState,
    onBack: () -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = { Text("Gestão de Manutenção") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.maintenanceRecords.isEmpty()) {
            EmptyStatePanel(
                title = "Nenhum registro de manutenção",
                subtitle = "Abra um equipamento na aba Inventário para registrar manutenções preventivas ou corretivas.",
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.maintenanceRecords, key = { it.id }) { rec ->
                    val statusColor = when (rec.status) {
                        MaintenanceStatus.CONCLUIDA -> StatusResolved
                        MaintenanceStatus.EM_ANDAMENTO -> StatusInProgress
                        MaintenanceStatus.AGENDADA -> StatusWaiting
                        MaintenanceStatus.CANCELADA -> MaterialTheme.colorScheme.outline
                    }
                    AccentStatusCard(accentColor = statusColor) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${rec.assetPatrimony} • ${rec.type.apiValue}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(rec.status.apiValue, statusColor)
                        }
                        Text(rec.description, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Técnico: ${rec.technicianName} • ${DateFormatters.formatDateTime(rec.performedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (rec.partsUsed.isNotBlank()) Text("Peças: ${rec.partsUsed}", style = MaterialTheme.typography.bodySmall)
                        if (rec.result.isNotBlank()) Text("Resultado: ${rec.result}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
