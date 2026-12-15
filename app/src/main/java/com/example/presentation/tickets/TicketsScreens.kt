package com.example.presentation.tickets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.domain.model.Asset
import com.example.domain.model.InstitutionalSector
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TechnicalCyan

@Composable
fun TicketsListScreen(
    uiState: HelpDeskUiState,
    onSelectTicket: (String) -> Unit,
    onCreateTicket: (String, String, TicketCategory, TicketPriority, String, Asset?, () -> Unit) -> Unit
) {
    val profile = uiState.currentProfile ?: return
    var searchQuery by remember { mutableStateOf("") }
    var selectedStatus by remember { mutableStateOf<TicketStatus?>(null) }
    var selectedPriority by remember { mutableStateOf<TicketPriority?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filtered = remember(uiState.tickets, searchQuery, selectedStatus, selectedPriority) {
        uiState.tickets.filter { t ->
            val matchesQuery = searchQuery.isBlank() ||
                t.protocol.contains(searchQuery, ignoreCase = true) ||
                t.title.contains(searchQuery, ignoreCase = true) ||
                t.sector.contains(searchQuery, ignoreCase = true) ||
                t.requesterName.contains(searchQuery, ignoreCase = true) ||
                t.requesterRank.code.contains(searchQuery, ignoreCase = true)
            val matchesStatus = selectedStatus == null || t.status == selectedStatus
            val matchesPriority = selectedPriority == null || t.priority == selectedPriority
            matchesQuery && matchesStatus && matchesPriority
        }
    }

    Scaffold(
        floatingActionButton = {
            if (RbacPolicy.canCreateTicket(profile)) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_ticket_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_create_ticket))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Central de Chamados",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por protocolo, título, setor ou solicitante...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tickets_search_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedStatus == null,
                        onClick = { selectedStatus = null },
                        label = { Text("Todos (${uiState.tickets.size})") }
                    )
                    TicketStatus.entries.forEach { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { selectedStatus = if (selectedStatus == status) null else status },
                            label = { Text(status.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TicketPriority.entries.forEach { prio ->
                        FilterChip(
                            selected = selectedPriority == prio,
                            onClick = { selectedPriority = if (selectedPriority == prio) null else prio },
                            label = { Text("Prioridade: ${prio.label}") }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    title = "Nenhum chamado encontrado",
                    subtitle = "Ajuste os filtros ou abra um novo chamado técnico para a equipe STI.",
                    actionLabel = if (RbacPolicy.canCreateTicket(profile)) "Abrir Chamado" else null,
                    onAction = if (RbacPolicy.canCreateTicket(profile)) ({ showCreateDialog = true }) else null
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { ticket ->
                        TicketListCard(ticket = ticket, onClick = { onSelectTicket(ticket.id) })
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateTicketDialog(
            defaultSector = profile.sector,
            assets = uiState.assets,
            isLoading = uiState.isLoading,
            onDismiss = { showCreateDialog = false },
            onSubmit = { title, desc, category, priority, sector, asset ->
                onCreateTicket(title, desc, category, priority, sector, asset) {
                    showCreateDialog = false
                }
            }
        )
    }
}

@Composable
private fun TicketListCard(ticket: Ticket, onClick: () -> Unit) {
    val isCommandPriority = ticket.requesterRank.isCommandPriority && !ticket.status.isClosedOrDone
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("ticket_card_${ticket.protocol}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCommandPriority) BrassGold.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isCommandPriority) 1.5.dp else 1.dp,
            color = if (isCommandPriority) BrassGold.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    StatusPill(
                        text = if (ticket.requesterRank.isCommandPriority) "PRIORIDADE ${ticket.requesterRank.priorityBadgeLabel}" else ticket.requesterRank.code,
                        color = if (ticket.requesterRank.isCommandPriority) BrassGold else TechnicalCyan
                    )
                }
                StatusPill(text = ticket.status.label, color = ticketStatusColor(ticket.status))
            }
            Text(
                text = ticket.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = ticket.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Solicitante: ${ticket.requesterName} • ${ticket.sector}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${ticket.category.label} • Técnico: ${ticket.assignedTechnicianName ?: "Aguardando atribuição"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(text = ticket.priority.label, color = ticketPriorityColor(ticket.priority))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateTicketDialog(
    defaultSector: String,
    assets: List<Asset>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, TicketCategory, TicketPriority, String, Asset?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(TicketCategory.HARDWARE) }
    var priority by remember { mutableStateOf(TicketPriority.MEDIA) }
    var sector by remember { mutableStateOf(defaultSector.ifBlank { InstitutionalSector.STI.label }) }
    var selectedAsset by remember { mutableStateOf<Asset?>(null) }
    var catExpanded by remember { mutableStateOf(false) }
    var assetExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo Chamado Técnico") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título do problema") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_ticket_title")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição detalhada") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("new_ticket_description")
                )
                OutlinedTextField(
                    value = sector,
                    onValueChange = { sector = it },
                    label = { Text("Setor solicitante") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = it }) {
                    OutlinedTextField(
                        value = category.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Categoria") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        TicketCategory.entries.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.label) },
                                onClick = {
                                    category = item
                                    catExpanded = false
                                }
                            )
                        }
                    }
                }
                Text("Prioridade", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TicketPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                if (assets.isNotEmpty()) {
                    ExposedDropdownMenuBox(expanded = assetExpanded, onExpandedChange = { assetExpanded = it }) {
                        OutlinedTextField(
                            value = selectedAsset?.let { "${it.patrimonyCode} — ${it.identification}" } ?: "Nenhum equipamento vinculado",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Equipamento relacionado (opcional)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = assetExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = assetExpanded, onDismissRequest = { assetExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Nenhum") },
                                onClick = {
                                    selectedAsset = null
                                    assetExpanded = false
                                }
                            )
                            assets.forEach { asset ->
                                DropdownMenuItem(
                                    text = { Text("${asset.patrimonyCode} — ${asset.identification}") },
                                    onClick = {
                                        selectedAsset = asset
                                        assetExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(title, description, category, priority, sector, selectedAsset) },
                enabled = !isLoading && title.trim().length >= 4 && description.trim().length >= 8,
                modifier = Modifier.testTag("submit_new_ticket_button")
            ) {
                Text("Registrar Chamado")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
