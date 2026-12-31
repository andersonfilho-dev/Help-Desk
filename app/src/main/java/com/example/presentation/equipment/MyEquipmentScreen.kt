package com.example.presentation.equipment

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.assetStatusColor
import com.example.core.designsystem.ticketStatusColor
import com.example.core.format.DateFormatters
import com.example.domain.model.Asset
import com.example.domain.model.MaintenanceRecord
import com.example.domain.model.Ticket
import com.example.domain.model.UserProfile
import com.example.presentation.HelpDeskUiState
import com.example.presentation.inventory.AssetQrLabelDialog
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TechnicalCyan

object MyEquipmentFilter {
    fun associatedWithUserOrSector(assets: List<Asset>, profile: UserProfile): List<Asset> {
        val sectorToken = profile.sector.substringBefore("—").trim()
        val sectorRegex = if (sectorToken.isNotBlank() && !sectorToken.equals("Não informado", ignoreCase = true)) {
            Regex("\\b${Regex.escape(sectorToken)}\\b", RegexOption.IGNORE_CASE)
        } else {
            null
        }
        val warToken = profile.warName.trim()
        val fullNameToken = profile.fullName.trim()
        return assets.filter { asset ->
            val matchesSector = sectorRegex?.let {
                it.containsMatchIn(asset.sector) || it.containsMatchIn(asset.location)
            } == true
            val matchesWar = warToken.length >= 2 && asset.responsibleName.contains(warToken, ignoreCase = true)
            val matchesFull = fullNameToken.length >= 3 && asset.responsibleName.contains(fullNameToken, ignoreCase = true)
            matchesSector || matchesWar || matchesFull
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyEquipmentScreen(
    uiState: HelpDeskUiState,
    onOpenTicket: (String) -> Unit,
    onBack: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    var searchQuery by remember { mutableStateOf("") }
    var onlyMineOrSector by remember { mutableStateOf(true) }
    var selectedAsset by remember { mutableStateOf<Asset?>(null) }

    val associatedAssets = remember(uiState.assets, profile) {
        MyEquipmentFilter.associatedWithUserOrSector(uiState.assets, profile)
    }

    val baseList = remember(onlyMineOrSector, associatedAssets, uiState.assets) {
        if (onlyMineOrSector) associatedAssets else uiState.assets
    }

    val filteredAssets = remember(baseList, searchQuery) {
        baseList.filter { asset ->
            searchQuery.isBlank() ||
                asset.patrimonyCode.contains(searchQuery, ignoreCase = true) ||
                asset.identification.contains(searchQuery, ignoreCase = true) ||
                asset.manufacturer.contains(searchQuery, ignoreCase = true) ||
                asset.model.contains(searchQuery, ignoreCase = true) ||
                asset.sector.contains(searchQuery, ignoreCase = true) ||
                asset.location.contains(searchQuery, ignoreCase = true) ||
                asset.ipAddress.contains(searchQuery, ignoreCase = true) ||
                asset.responsibleName.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Meus Equipamentos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Consulta somente leitura · ${profile.sector}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("my_equipment_back_button")
                    ) {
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
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClearableSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Buscar por patrimônio, modelo ou localização...",
                    modifier = Modifier.testTag("my_equipment_search")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = onlyMineOrSector,
                        onClick = { onlyMineOrSector = true },
                        label = { Text("Meu setor (${associatedAssets.size})") },
                        modifier = Modifier.testTag("my_equipment_filter_sector")
                    )
                    FilterChip(
                        selected = !onlyMineOrSector,
                        onClick = { onlyMineOrSector = false },
                        label = { Text("Todos autorizados (${uiState.assets.size})") },
                        modifier = Modifier.testTag("my_equipment_filter_all")
                    )
                }
            }

            if (filteredAssets.isEmpty()) {
                EmptyStatePanel(
                    title = "Nenhum equipamento localizado",
                    subtitle = if (onlyMineOrSector && uiState.assets.isNotEmpty()) {
                        "Não há equipamentos vinculados diretamente ao seu setor. Toque em 'Todos autorizados' para consultar os demais itens."
                    } else {
                        "Nenhum equipamento cadastrado para consulta no momento."
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredAssets, key = { it.id }) { asset ->
                        ReadOnlyAssetCard(
                            asset = asset,
                            onClick = { selectedAsset = asset }
                        )
                    }
                }
            }
        }
    }

    selectedAsset?.let { asset ->
        val relatedTickets = remember(uiState.tickets, asset.id) {
            uiState.tickets.filter { it.assetId == asset.id }
        }
        val relatedMaintenances = remember(uiState.maintenanceRecords, asset.id) {
            uiState.maintenanceRecords.filter { it.assetId == asset.id }
        }
        ReadOnlyAssetDetailDialog(
            asset = asset,
            relatedTickets = relatedTickets,
            relatedMaintenances = relatedMaintenances,
            onOpenTicket = { ticketId ->
                selectedAsset = null
                onOpenTicket(ticketId)
            },
            onDismiss = { selectedAsset = null }
        )
    }
}

@Composable
private fun ReadOnlyAssetCard(
    asset: Asset,
    onClick: () -> Unit
) {
    val statusColor = assetStatusColor(asset.status)
    AccentStatusCard(
        accentColor = statusColor,
        onClick = onClick,
        modifier = Modifier.testTag("my_equipment_card_${asset.patrimonyCode.ifBlank { asset.id }}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconBadge(
                    icon = Icons.Filled.Computer,
                    tint = TechnicalCyan,
                    containerSize = 30.dp,
                    iconSize = 16.dp,
                    shape = RoundedCornerShape(9.dp)
                )
                Text(
                    text = asset.displayPatrimony,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                    color = if (asset.patrimonyCode.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            StatusPill(asset.status.apiValue, statusColor)
        }

        val hardwareLine = listOfNotNull(
            asset.identification.ifBlank { null },
            listOf(asset.type.label, asset.manufacturer, asset.model)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        Text(
            text = hardwareLine,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = buildString {
                    append(asset.displayPlace)
                    if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                        append(" · IP ${asset.ipAddress}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = "${asset.type.responsibleLabel}: ${asset.responsibleName.ifBlank { "Disponível / Seção" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReadOnlyAssetDetailDialog(
    asset: Asset,
    relatedTickets: List<Ticket>,
    relatedMaintenances: List<MaintenanceRecord>,
    onOpenTicket: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showQrLabel by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = asset.displayPatrimony,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    color = if (asset.patrimonyCode.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = asset.identification.ifBlank { "${asset.type.label} ${asset.model}".trim() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Tipo: ${asset.type.label}", style = MaterialTheme.typography.bodySmall)
                        val brandModel = listOf(asset.manufacturer, asset.model).filter { it.isNotBlank() }.joinToString(" ")
                        if (brandModel.isNotBlank()) {
                            Text("Fabricante / Modelo: $brandModel", style = MaterialTheme.typography.bodySmall)
                        }
                        if (asset.specsSummary.isNotBlank()) {
                            Text("${asset.type.specsLabel}: ${asset.specsSummary}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (!asset.serialNumber.isNullOrBlank()) {
                            Text("Nº de Série: ${asset.serialNumber}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Seção / Local: ${asset.displayPlace}", style = MaterialTheme.typography.bodySmall)
                        if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                            Text("Endereço IP: ${asset.ipAddress}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("${asset.type.responsibleLabel}: ${asset.responsibleName.ifBlank { "Disponível / Seção" }}", style = MaterialTheme.typography.bodySmall)
                        Text("Situação: ${asset.status.apiValue} (${asset.conditionState.apiValue})", style = MaterialTheme.typography.bodySmall)
                    }
                }

                OutlinedButton(
                    onClick = { showQrLabel = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("my_equipment_qr_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Ver Etiqueta QR")
                }

                HorizontalDivider()

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(16.dp), tint = TechnicalCyan)
                    Text("Chamados relacionados (${relatedTickets.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                if (relatedTickets.isEmpty()) {
                    Text(
                        text = "Nenhum chamado associado a este equipamento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    relatedTickets.take(4).forEach { ticket ->
                        Surface(
                            onClick = { onOpenTicket(ticket.id) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ticket.protocol, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.primary)
                                    Text(ticket.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                StatusPill(ticket.status.label, ticketStatusColor(ticket.status))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp), tint = TechnicalCyan)
                    Text("Histórico de manutenções (${relatedMaintenances.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                if (relatedMaintenances.isEmpty()) {
                    Text(
                        text = "Nenhuma manutenção registrada para este equipamento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    relatedMaintenances.take(4).forEach { record ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${record.type.apiValue} · ${record.status.apiValue}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(record.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(DateFormatters.formatShortDate(record.performedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )

    if (showQrLabel) {
        AssetQrLabelDialog(
            asset = asset,
            onDismiss = { showQrLabel = false }
        )
    }
}
