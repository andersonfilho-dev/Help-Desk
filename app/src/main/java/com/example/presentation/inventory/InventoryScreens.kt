package com.example.presentation.inventory

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.domain.model.AccountStatus
import com.example.domain.model.Asset
import com.example.domain.model.AssetCondition
import com.example.domain.model.AssetStatus
import com.example.domain.model.AssetType
import com.example.domain.model.MaintenanceStatus
import com.example.domain.model.MaintenanceType
import com.example.domain.model.SectorOption
import com.example.domain.model.UserProfile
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
        String, String, String, AssetCondition, AssetStatus, String?, String, () -> Unit
    ) -> Unit,
    onUpdateAsset: (
        String, String, String, AssetType, String, String, String?, String, String,
        String, String, String, AssetCondition, AssetStatus, String?, String, () -> Unit
    ) -> Unit,
    onUpdateAssetStatus: (String, AssetStatus, AssetCondition) -> Unit,
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit,
    onOpenQrCenter: () -> Unit = {},
    onOpenTicketForAsset: (Asset) -> Unit = {}
) {
    val profile = uiState.currentProfile ?: return
    val canManage = RbacPolicy.canManageInventory(profile)
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<AssetType?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var prefillPatrimony by remember { mutableStateOf("") }
    var prefillSnapshot by remember { mutableStateOf<QrAssetSnapshot?>(null) }
    var editingAsset by remember { mutableStateOf<Asset?>(null) }
    var selectedAssetId by remember { mutableStateOf<String?>(null) }
    var qrLabelAsset by remember { mutableStateOf<Asset?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }

    val filtered = remember(uiState.assets, query, selectedType) {
        uiState.assets.filter { a ->
            val qMatch = query.isBlank() ||
                a.patrimonyCode.contains(query, ignoreCase = true) ||
                a.identification.contains(query, ignoreCase = true) ||
                a.sector.contains(query, ignoreCase = true) ||
                a.location.contains(query, ignoreCase = true) ||
                a.ipAddress.contains(query, ignoreCase = true) ||
                a.responsibleName.contains(query, ignoreCase = true) ||
                a.manufacturer.contains(query, ignoreCase = true) ||
                a.model.contains(query, ignoreCase = true) ||
                a.specsSummary.contains(query, ignoreCase = true)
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
                    subtitle = "Controle adaptativo de equipamentos, IP, seção e posse",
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClearableSearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Buscar nome, patrimônio, IP, seção...",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inventory_search_input")
                    )
                    FilledTonalIconButton(
                        onClick = { showQrScanner = true },
                        modifier = Modifier.testTag("inventory_scan_qr_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.cd_scan_qr)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onOpenQrCenter,
                        modifier = Modifier.testTag("inventory_qr_center_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCode2,
                            contentDescription = "Central de QR Code"
                        )
                    }
                }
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
                    title = "Nenhum equipamento encontrado",
                    subtitle = "Cadastre desktops, notebooks, impressoras, ativos de rede ou periféricos — só o tipo e a identificação são obrigatórios.",
                    actionLabel = if (canManage) "Cadastrar Equipamento" else null,
                    onAction = if (canManage) ({ showCreateDialog = true }) else null
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { asset ->
                        AssetCard(
                            asset = asset,
                            onShowQrLabel = { qrLabelAsset = asset },
                            onClick = { selectedAssetId = asset.id }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AssetFormDialog(
            initialAsset = null,
            prefillPatrimony = prefillPatrimony,
            prefillSnapshot = prefillSnapshot,
            sectors = uiState.sectors,
            profiles = uiState.allProfiles,
            isLoading = uiState.isLoading,
            onDismiss = {
                showCreateDialog = false
                prefillPatrimony = ""
                prefillSnapshot = null
            },
            onSubmit = { pat, id, type, mfg, mod, serial, sec, loc, ip, resp, specs, cond, status, war, notes ->
                onCreateAsset(pat, id, type, mfg, mod, serial, sec, loc, ip, resp, specs, cond, status, war, notes) {
                    showCreateDialog = false
                    prefillPatrimony = ""
                    prefillSnapshot = null
                }
            }
        )
    }

    editingAsset?.let { target ->
        AssetFormDialog(
            initialAsset = target,
            prefillPatrimony = "",
            sectors = uiState.sectors,
            profiles = uiState.allProfiles,
            isLoading = uiState.isLoading,
            onDismiss = { editingAsset = null },
            onSubmit = { pat, id, type, mfg, mod, serial, sec, loc, ip, resp, specs, cond, status, war, notes ->
                onUpdateAsset(
                    target.id,
                    pat, id, type, mfg, mod, serial, sec, loc, ip, resp, specs, cond, status, war, notes
                ) {
                    editingAsset = null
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
            onEdit = { editingAsset = asset },
            onShowQrLabel = { qrLabelAsset = asset },
            onOpenTicketForAsset = {
                selectedAssetId = null
                onOpenTicketForAsset(asset)
            },
            onUpdateStatus = onUpdateAssetStatus,
            onCreateMaintenance = onCreateMaintenance,
            onDismiss = { selectedAssetId = null }
        )
    }

    qrLabelAsset?.let { asset ->
        AssetQrLabelDialog(
            asset = asset,
            onDismiss = { qrLabelAsset = null }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            onCodeScanned = { rawCode ->
                showQrScanner = false
                val parsed = AssetQrCodec.parseQrPayload(rawCode, uiState.assets)
                if (parsed.matchedAsset != null) {
                    selectedAssetId = parsed.matchedAsset.id
                } else {
                    val code = AssetQrCodec.extractSearchFallback(rawCode)
                    if (canManage) {
                        prefillSnapshot = parsed.snapshot
                        prefillPatrimony = parsed.snapshot?.patrimonyCode?.ifBlank { code } ?: code
                        showCreateDialog = true
                    } else {
                        query = code
                    }
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }
}

@Composable
private fun AssetCard(
    asset: Asset,
    onShowQrLabel: () -> Unit,
    onClick: () -> Unit
) {
    val statusColor = assetStatusColor(asset.status)
    val hardwareLine = listOfNotNull(
        asset.type.label,
        listOf(asset.manufacturer, asset.model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .takeIf { it.isNotBlank() },
        asset.specsSummary.takeIf { it.isNotBlank() }
    ).joinToString(" • ")

    AccentStatusCard(
        accentColor = statusColor,
        onClick = onClick,
        modifier = Modifier.testTag("asset_card_${asset.id}")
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
                    text = asset.displayPatrimony,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = if (asset.patrimonyCode.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StatusPill(asset.status.apiValue, statusColor)
                IconButton(
                    onClick = onShowQrLabel,
                    modifier = Modifier.testTag("asset_card_qr_${asset.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = "Etiqueta QR de ${asset.identification}",
                        tint = TechnicalCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Text(asset.identification, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = hardwareLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val details = buildList {
            add("Seção/Local: ${asset.displayPlace}")
            if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                add("IP: ${asset.ipAddress}")
            }
            add("Com: ${asset.responsibleName.ifBlank { "Disponível / Seção" }}")
            add("Estado: ${asset.conditionState.apiValue}")
        }.joinToString(" • ")
        Text(
            text = details,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AssetFormDialog(
    initialAsset: Asset?,
    prefillPatrimony: String,
    prefillSnapshot: QrAssetSnapshot? = null,
    sectors: List<SectorOption>,
    profiles: List<UserProfile>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        String, String, AssetType, String, String, String?, String, String,
        String, String, String, AssetCondition, AssetStatus, String?, String
    ) -> Unit
) {
    val isEditing = initialAsset != null
    val snapshotType = remember(prefillSnapshot) {
        prefillSnapshot?.typeLabel?.takeIf { it.isNotBlank() }?.let { AssetType.fromApi(it) }
    }
    var type by remember(initialAsset, snapshotType) {
        mutableStateOf(initialAsset?.type ?: snapshotType ?: AssetType.DESKTOP)
    }
    var identification by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.identification ?: prefillSnapshot?.identification.orEmpty())
    }
    var patrimony by remember(initialAsset, prefillPatrimony, prefillSnapshot) {
        mutableStateOf(initialAsset?.patrimonyCode ?: prefillSnapshot?.patrimonyCode?.ifBlank { prefillPatrimony } ?: prefillPatrimony)
    }
    var sector by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.sector ?: prefillSnapshot?.sector.orEmpty())
    }
    var location by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.location ?: prefillSnapshot?.location.orEmpty())
    }
    var ipAddress by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.ipAddress ?: prefillSnapshot?.ipAddress.orEmpty())
    }
    var responsible by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.responsibleName ?: prefillSnapshot?.responsibleName.orEmpty())
    }
    var specsSummary by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.specsSummary ?: prefillSnapshot?.specsSummary.orEmpty())
    }

    var manufacturer by remember(initialAsset) { mutableStateOf(initialAsset?.manufacturer.orEmpty()) }
    var model by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.model ?: prefillSnapshot?.brandModel.orEmpty())
    }
    var serial by remember(initialAsset, prefillSnapshot) {
        mutableStateOf(initialAsset?.serialNumber ?: prefillSnapshot?.serialNumber.orEmpty())
    }
    var condition by remember(initialAsset) { mutableStateOf(initialAsset?.conditionState ?: AssetCondition.BOM) }
    var status by remember(initialAsset) { mutableStateOf(initialAsset?.status ?: AssetStatus.ATIVO) }
    var warranty by remember(initialAsset) { mutableStateOf(initialAsset?.warrantyUntil.orEmpty()) }
    var notes by remember(initialAsset) { mutableStateOf(initialAsset?.notes.orEmpty()) }

    val hasExtraPopulated = remember(initialAsset) {
        initialAsset != null && (
            initialAsset.manufacturer.isNotBlank() ||
                initialAsset.model.isNotBlank() ||
                !initialAsset.serialNumber.isNullOrBlank() ||
                !initialAsset.warrantyUntil.isNullOrBlank() ||
                initialAsset.notes.isNotBlank() ||
                initialAsset.conditionState != AssetCondition.BOM ||
                initialAsset.status != AssetStatus.ATIVO
            )
    }
    var showExtraFields by remember(initialAsset) { mutableStateOf(hasExtraPopulated) }
    var sectorMenuExpanded by remember { mutableStateOf(false) }
    var responsibleMenuExpanded by remember { mutableStateOf(false) }

    val activeSectors = remember(sectors) {
        sectors.filter { it.isActive }.map { it.name.trim() }.filter { it.isNotBlank() }.distinct()
    }
    val approvedUsers = remember(profiles) {
        profiles.filter { it.status == AccountStatus.APROVADO }
            .map { profile ->
                val shortRank = profile.rank.shortTitle.takeIf { it.isNotBlank() }
                val label = listOfNotNull(shortRank, profile.warName.ifBlank { profile.fullName })
                    .joinToString(" ")
                    .trim()
                label to profile.sector
            }
            .filter { it.first.isNotBlank() }
            .distinctBy { it.first.lowercase() }
            .sortedBy { it.first }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (isEditing) "Editar Equipamento" else "Cadastrar Equipamento")
                Text(
                    text = "Apenas o tipo e a identificação são obrigatórios. Todo o restante é opcional e editável.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "1. Tipo de equipamento *",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssetType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("asset_type_chip_${t.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = identification,
                    onValueChange = { identification = it },
                    label = { Text(type.identificationLabel) },
                    placeholder = { Text(type.identificationHint) },
                    supportingText = { Text("Obrigatório (mínimo 2 caracteres)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_identification_input")
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = sector,
                        onValueChange = { sector = it },
                        label = { Text("Seção onde está (opcional)") },
                        placeholder = { Text("Ex.: STI, 1ª Seção, Almoxarifado") },
                        singleLine = true,
                        trailingIcon = {
                            if (activeSectors.isNotEmpty()) {
                                IconButton(
                                    onClick = { sectorMenuExpanded = true },
                                    modifier = Modifier.testTag("asset_sector_picker_button")
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = "Selecionar seção cadastrada"
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("asset_sector_input")
                    )
                    DropdownMenu(
                        expanded = sectorMenuExpanded,
                        onDismissRequest = { sectorMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Não informada (limpar)") },
                            onClick = {
                                sector = ""
                                sectorMenuExpanded = false
                            }
                        )
                        activeSectors.forEach { sectorName ->
                            DropdownMenuItem(
                                text = { Text(sectorName) },
                                onClick = {
                                    sector = sectorName
                                    sectorMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Sala / Mesa / Rack (opcional)") },
                    placeholder = { Text("Ex.: Sala 02, Mesa 3 ou Rack Principal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_location_input")
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = responsible,
                        onValueChange = { responsible = it },
                        label = { Text("${type.responsibleLabel} (opcional)") },
                        placeholder = { Text("Ex.: 3º Sgt Silva ou Disponível na seção") },
                        singleLine = true,
                        trailingIcon = {
                            if (approvedUsers.isNotEmpty()) {
                                IconButton(
                                    onClick = { responsibleMenuExpanded = true },
                                    modifier = Modifier.testTag("asset_responsible_picker_button")
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = "Selecionar militar ou servidor"
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("asset_responsible_input")
                    )
                    DropdownMenu(
                        expanded = responsibleMenuExpanded,
                        onDismissRequest = { responsibleMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Disponível / Na seção (limpar)") },
                            onClick = {
                                responsible = ""
                                responsibleMenuExpanded = false
                            }
                        )
                        approvedUsers.forEach { (displayName, userSector) ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(displayName)
                                        if (userSector.isNotBlank()) {
                                            Text(
                                                text = userSector,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    responsible = displayName
                                    if (sector.isBlank() && userSector.isNotBlank()) {
                                        sector = userSector
                                    }
                                    responsibleMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = type.supportsNetworkIp) {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text("Endereço IP (opcional)") },
                        placeholder = { Text("Ex.: 10.67.12.45 ou DHCP") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("asset_ip_input")
                    )
                }

                OutlinedTextField(
                    value = patrimony,
                    onValueChange = { patrimony = it },
                    label = { Text("Nº Patrimônio (opcional)") },
                    placeholder = { Text("Deixe vazio se a máquina não tiver plaqueta") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_patrimony_input")
                )

                OutlinedTextField(
                    value = specsSummary,
                    onValueChange = { specsSummary = it },
                    label = { Text("${type.specsLabel} (opcional)") },
                    placeholder = { Text(type.specsHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_specs_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { showExtraFields = !showExtraFields }
                        .testTag("asset_extra_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dados complementares (opcionais)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Marca, modelo, série, situação, conservação e observações",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showExtraFields) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (showExtraFields) "Ocultar dados complementares" else "Exibir dados complementares"
                        )
                    }
                }

                AnimatedVisibility(visible = showExtraFields) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manufacturer,
                            onValueChange = { manufacturer = it },
                            label = { Text("Fabricante (opcional)") },
                            placeholder = { Text("Ex.: Dell, Lenovo, HP, MikroTik") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("Modelo (opcional)") },
                            placeholder = { Text("Ex.: OptiPlex 7090, ThinkPad E14") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = serial,
                            onValueChange = { serial = it },
                            label = { Text("Nº de Série (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Situação operacional",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssetStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = status == st,
                                    onClick = { status = st },
                                    label = { Text(st.apiValue) }
                                )
                            }
                        }
                        Text(
                            text = "Estado de conservação",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssetCondition.entries.forEach { cond ->
                                FilterChip(
                                    selected = condition == cond,
                                    onClick = { condition = cond },
                                    label = { Text(cond.apiValue) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = warranty,
                            onValueChange = { warranty = it },
                            label = { Text("Garantia (opcional)") },
                            placeholder = { Text("Ex.: 2027-12") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Observações (opcional)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val effectiveIp = if (type.supportsNetworkIp) ipAddress.trim() else ""
                    onSubmit(
                        patrimony.trim(),
                        identification.trim(),
                        type,
                        manufacturer.trim(),
                        model.trim(),
                        serial.trim().ifBlank { null },
                        sector.trim(),
                        location.trim(),
                        effectiveIp,
                        responsible.trim(),
                        specsSummary.trim(),
                        condition,
                        status,
                        warranty.trim().ifBlank { null },
                        notes.trim()
                    )
                },
                enabled = !isLoading && identification.trim().length >= 2,
                modifier = Modifier.testTag("asset_form_save_button")
            ) {
                Text(if (isEditing) "Salvar alterações" else "Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun AssetDetailDialog(
    asset: Asset,
    maintenanceHistory: List<com.example.domain.model.MaintenanceRecord>,
    canManage: Boolean,
    onEdit: () -> Unit,
    onShowQrLabel: () -> Unit,
    onOpenTicketForAsset: () -> Unit,
    onUpdateStatus: (String, AssetStatus, AssetCondition) -> Unit,
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var showMaintForm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = asset.displayPatrimony,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = if (asset.patrimonyCode.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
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
                Text("Seção: ${asset.sector.ifBlank { "Não informada" }}", style = MaterialTheme.typography.bodySmall)
                if (asset.location.isNotBlank()) {
                    Text("Sala / Local: ${asset.location}", style = MaterialTheme.typography.bodySmall)
                }
                if (asset.type.supportsNetworkIp) {
                    Text("Endereço IP: ${asset.ipAddress.ifBlank { "Não informado" }}", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = "${asset.type.responsibleLabel}: ${asset.responsibleName.ifBlank { "Disponível / Seção" }}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (asset.specsSummary.isNotBlank()) {
                    Text("${asset.type.specsLabel}: ${asset.specsSummary}", style = MaterialTheme.typography.bodySmall)
                }
                val brandModel = listOf(asset.manufacturer, asset.model).filter { it.isNotBlank() }.joinToString(" ")
                if (brandModel.isNotBlank()) {
                    Text("Fabricante / Modelo: $brandModel", style = MaterialTheme.typography.bodySmall)
                }
                if (!asset.serialNumber.isNullOrBlank()) {
                    Text("Nº de Série: ${asset.serialNumber}", style = MaterialTheme.typography.bodySmall)
                }
                Text("Conservação: ${asset.conditionState.apiValue}", style = MaterialTheme.typography.bodySmall)
                if (!asset.warrantyUntil.isNullOrBlank()) {
                    Text("Garantia: ${asset.warrantyUntil}", style = MaterialTheme.typography.bodySmall)
                }
                if (asset.notes.isNotBlank()) {
                    Text("Observações: ${asset.notes}", style = MaterialTheme.typography.bodySmall)
                }

                OutlinedButton(
                    onClick = onShowQrLabel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_qr_label_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gerar Etiqueta QR")
                }

                Button(
                    onClick = onOpenTicketForAsset,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_detail_open_ticket_button")
                ) {
                    Text("Abrir Chamado desta Máquina")
                }

                if (canManage) {
                    HorizontalDivider()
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
                    FilledTonalButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_asset_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Editar tudo no equipamento")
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

                HorizontalDivider()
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
        title = { Text("Manutenção — ${asset.patrimonyCode.ifBlank { asset.identification }}") },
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
