package com.example.presentation.inventory

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.assetStatusColor
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.core.qr.QrScanResult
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
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrCenterScreen(
    uiState: HelpDeskUiState,
    onOpenTicketWizardForAsset: (Asset) -> Unit,
    onOpenTicketWizardManual: (String) -> Unit,
    onCreateAsset: (
        String, String, AssetType, String, String, String?, String, String,
        String, String, String, AssetCondition, AssetStatus, String?, String, () -> Unit
    ) -> Unit,
    onCreateMaintenance: (Asset, MaintenanceType, String, MaintenanceStatus, String, String, String, () -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val canManage = RbacPolicy.canManageInventory(profile)
    val context = LocalContext.current

    var query by remember { mutableStateOf("") }
    var onlyNoPatrimony by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf<AssetType?>(null) }
    var batchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    var showScanner by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<QrScanResult?>(null) }
    var previewSnapshot by remember { mutableStateOf<QrAssetSnapshot?>(null) }
    var showCustomGenerator by remember { mutableStateOf(false) }
    var maintTargetAsset by remember { mutableStateOf<Asset?>(null) }

    val filteredAssets = remember(uiState.assets, query, onlyNoPatrimony, selectedType) {
        uiState.assets.filter { asset ->
            val qMatch = query.isBlank() ||
                asset.identification.contains(query, ignoreCase = true) ||
                asset.patrimonyCode.contains(query, ignoreCase = true) ||
                asset.sector.contains(query, ignoreCase = true) ||
                asset.location.contains(query, ignoreCase = true) ||
                asset.ipAddress.contains(query, ignoreCase = true) ||
                asset.responsibleName.contains(query, ignoreCase = true)
            val patMatch = !onlyNoPatrimony || asset.patrimonyCode.isBlank()
            val typeMatch = selectedType == null || asset.type == selectedType
            qMatch && patMatch && typeMatch
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Gerador & Leitor QR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Etiquetas inteligentes com todos os dados da máquina",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("qr_center_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            batchMode = !batchMode
                            if (!batchMode) selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("qr_center_batch_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = "Imprimir folha A4 em lote",
                            tint = if (batchMode) TechnicalCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            AnimatedVisibility(visible = batchMode) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val visibleIds = filteredAssets.map { it.id }.toSet()
                                selectedIds = if (selectedIds.containsAll(visibleIds) && visibleIds.isNotEmpty()) {
                                    emptySet()
                                } else {
                                    selectedIds + visibleIds
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                if (filteredAssets.isNotEmpty() && selectedIds.containsAll(filteredAssets.map { it.id })) {
                                    "Limpar"
                                } else {
                                    "Todos (${filteredAssets.size})"
                                }
                            )
                        }
                        Button(
                            onClick = {
                                val targets = uiState.assets.filter { it.id in selectedIds }
                                if (targets.isNotEmpty()) {
                                    runCatching {
                                        val uri = AssetQrCodec.exportStickerSheetPdfUri(context, targets)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/pdf"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, "Folha Etiquetas QR — 4º DSup (${targets.size})")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Imprimir / Compartilhar Folha PDF"))
                                    }
                                }
                            },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("qr_center_export_pdf_button")
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gerar PDF (${selectedIds.size})")
                        }
                    }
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
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.35f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Brush.linearGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Filled.QrCode2,
                                    tint = TechnicalCyan,
                                    containerSize = 42.dp,
                                    iconSize = 24.dp,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Identificação Rápida STI",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Leia o QR da máquina para ver seção, IP, posse e abrir o chamado pronto, ou gere etiquetas novas.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.8f)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showScanner = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TechnicalCyan,
                                        contentColor = NavyDeep
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("qr_center_scan_button")
                                ) {
                                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Ler QR Code", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showCustomGenerator = true },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("qr_center_custom_button")
                                ) {
                                    Icon(Icons.Filled.AddCircle, contentDescription = null, tint = BrassGold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Novo QR", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ClearableSearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = "Buscar máquina, IP, seção ou usuário...",
                            modifier = Modifier.testTag("qr_center_search_input")
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = onlyNoPatrimony,
                                onClick = { onlyNoPatrimony = !onlyNoPatrimony },
                                label = {
                                    val count = uiState.assets.count { it.patrimonyCode.isBlank() }
                                    Text("Sem patrimônio ($count)")
                                }
                            )
                            AssetType.entries.forEach { t ->
                                FilterChip(
                                    selected = selectedType == t,
                                    onClick = { selectedType = if (selectedType == t) null else t },
                                    label = { Text(t.label) }
                                )
                            }
                        }
                    }
                }

                if (filteredAssets.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            title = "Nenhum equipamento listado",
                            subtitle = "Cadastre equipamentos ou toque em \"Novo QR\" acima para gerar uma etiqueta agora.",
                            actionLabel = "Gerar Novo QR",
                            onAction = { showCustomGenerator = true }
                        )
                    }
                } else {
                    items(filteredAssets, key = { it.id }) { asset ->
                        val isSelected = asset.id in selectedIds
                        AccentStatusCard(
                            accentColor = assetStatusColor(asset.status),
                            onClick = {
                                if (batchMode) {
                                    selectedIds = if (isSelected) selectedIds - asset.id else selectedIds + asset.id
                                } else {
                                    previewSnapshot = QrAssetSnapshot.fromAsset(asset)
                                }
                            },
                            modifier = Modifier.testTag("qr_center_asset_card_${asset.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (batchMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedIds = if (checked) selectedIds + asset.id else selectedIds - asset.id
                                        }
                                    )
                                } else {
                                    IconBadge(
                                        icon = Icons.Filled.Computer,
                                        tint = TechnicalCyan,
                                        containerSize = 38.dp,
                                        iconSize = 20.dp,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = asset.identification,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(asset.displayPatrimony)
                                            append(" · ")
                                            append(asset.displayPlace)
                                            if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                                                append(" · IP ${asset.ipAddress}")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (asset.responsibleName.isNotBlank()) {
                                        Text(
                                            text = "Com: ${asset.responsibleName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (!batchMode) {
                                    FilledTonalButton(
                                        onClick = { previewSnapshot = QrAssetSnapshot.fromAsset(asset) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("qr_center_item_btn_${asset.id}")
                                    ) {
                                        Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("QR")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScanner) {
        QrScannerDialog(
            title = "Ler QR Code da Máquina",
            onCodeScanned = { raw ->
                showScanner = false
                scanResult = AssetQrCodec.parseQrPayload(raw, uiState.assets)
            },
            onDismiss = { showScanner = false }
        )
    }

    scanResult?.let { result ->
        val matched = result.matchedAsset
        val openTickets = matched?.let { a ->
            uiState.tickets.count { it.assetId == a.id && !it.status.isClosedOrDone }
        } ?: 0
        val maintCount = matched?.let { a ->
            uiState.maintenanceRecords.count { it.assetId == a.id }
        } ?: 0

        ScannedAssetSummaryDialog(
            scanResult = result,
            canManageInventory = canManage,
            relatedOpenTicketsCount = openTickets,
            maintenanceCount = maintCount,
            onOpenTicketForAsset = { targetAsset ->
                scanResult = null
                onOpenTicketWizardForAsset(targetAsset)
            },
            onShowQrLabel = { snap ->
                scanResult = null
                previewSnapshot = snap
            },
            onRegisterMaintenance = { targetAsset ->
                scanResult = null
                maintTargetAsset = targetAsset
            },
            onOpenTicketWithManualCode = { code ->
                scanResult = null
                onOpenTicketWizardManual(code)
            },
            onDismiss = { scanResult = null }
        )
    }

    previewSnapshot?.let { snap ->
        AssetQrLabelDialog(
            snapshot = snap,
            onDismiss = { previewSnapshot = null }
        )
    }

    if (showCustomGenerator) {
        QuickQrGeneratorDialog(
            canSaveToInventory = canManage,
            defaultSector = profile.sector,
            isLoading = uiState.isLoading,
            onGenerateOnly = { snap ->
                showCustomGenerator = false
                previewSnapshot = snap
            },
            onSaveAndGenerate = { snap, type ->
                onCreateAsset(
                    snap.patrimonyCode,
                    snap.identification,
                    type,
                    "",
                    snap.brandModel,
                    snap.serialNumber.ifBlank { null },
                    snap.sector,
                    snap.location,
                    snap.ipAddress,
                    snap.responsibleName,
                    snap.specsSummary,
                    AssetCondition.BOM,
                    AssetStatus.ATIVO,
                    null,
                    "Gerado via Central de QR Code"
                ) {
                    showCustomGenerator = false
                    previewSnapshot = snap
                }
            },
            onDismiss = { showCustomGenerator = false }
        )
    }

    maintTargetAsset?.let { asset ->
        RegisterMaintenanceDialog(
            asset = asset,
            onDismiss = { maintTargetAsset = null },
            onSubmit = { type, desc, st, parts, obs, res ->
                onCreateMaintenance(asset, type, desc, st, parts, obs, res) {
                    maintTargetAsset = null
                }
            }
        )
    }
}

@Composable
private fun QuickQrGeneratorDialog(
    canSaveToInventory: Boolean,
    defaultSector: String,
    isLoading: Boolean,
    onGenerateOnly: (QrAssetSnapshot) -> Unit,
    onSaveAndGenerate: (QrAssetSnapshot, AssetType) -> Unit,
    onDismiss: () -> Unit
) {
    var type by remember { mutableStateOf(AssetType.DESKTOP) }
    var identification by remember { mutableStateOf("") }
    var patrimony by remember { mutableStateOf("") }
    var sector by remember { mutableStateOf(defaultSector) }
    var location by remember { mutableStateOf("") }
    var ipAddress by remember { mutableStateOf("") }
    var responsible by remember { mutableStateOf("") }
    var brandModel by remember { mutableStateOf("") }
    var specs by remember { mutableStateOf("") }
    var alsoSaveInventory by remember { mutableStateOf(canSaveToInventory) }

    val snapshot = remember(
        type, identification, patrimony, sector, location, ipAddress, responsible, brandModel, specs
    ) {
        QrAssetSnapshot(
            patrimonyCode = patrimony.trim(),
            identification = identification.trim(),
            typeLabel = type.apiValue,
            sector = sector.trim(),
            location = location.trim(),
            ipAddress = if (type.supportsNetworkIp) ipAddress.trim() else "",
            responsibleName = responsible.trim(),
            brandModel = brandModel.trim(),
            specsSummary = specs.trim(),
            statusLabel = AssetStatus.ATIVO.apiValue
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.QrCode2, contentDescription = null, tint = TechnicalCyan)
                Text("Gerador de QR Code")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Todos os campos preenchidos ficam gravados no QR Code para identificação imediata em ocorrências.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssetType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = identification,
                    onValueChange = { identification = it },
                    label = { Text(type.identificationLabel) },
                    placeholder = { Text(type.identificationHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_qr_identification_input")
                )
                OutlinedTextField(
                    value = sector,
                    onValueChange = { sector = it },
                    label = { Text("Seção onde está") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Sala / Mesa / Rack (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AnimatedVisibility(visible = type.supportsNetworkIp) {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text("Endereço IP (opcional)") },
                        placeholder = { Text("Ex.: 10.67.12.45") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = responsible,
                    onValueChange = { responsible = it },
                    label = { Text("${type.responsibleLabel} (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = patrimony,
                    onValueChange = { patrimony = it },
                    label = { Text("Nº Patrimônio (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = brandModel,
                    onValueChange = { brandModel = it },
                    label = { Text("Marca / Modelo (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = specs,
                    onValueChange = { specs = it },
                    label = { Text("${type.specsLabel} (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (canSaveToInventory) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alsoSaveInventory = !alsoSaveInventory }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Salvar também no Inventário",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Cadastra a máquina na base STI automaticamente",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = alsoSaveInventory,
                            onCheckedChange = { alsoSaveInventory = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canSaveToInventory && alsoSaveInventory) {
                        onSaveAndGenerate(snapshot, type)
                    } else {
                        onGenerateOnly(snapshot)
                    }
                },
                enabled = !isLoading && identification.trim().length >= 2,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("quick_qr_generate_button")
            ) {
                Text("Gerar Etiqueta QR")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
