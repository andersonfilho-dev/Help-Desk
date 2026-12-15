package com.example.presentation.tickets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.domain.model.Asset
import com.example.domain.model.InstitutionalSector
import com.example.domain.model.Ticket
import com.example.domain.model.TicketAttachment
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.TechnicalCyan

@Composable
fun TicketsListScreen(
    uiState: HelpDeskUiState,
    onSelectTicket: (String) -> Unit,
    onCreateTicket: (String, String, TicketCategory, TicketPriority, String, Asset?, List<TicketAttachment>, () -> Unit) -> Unit
) {
    val profile = uiState.currentProfile ?: return
    var searchQuery by remember { mutableStateOf("") }
    var selectedStatus by remember { mutableStateOf<TicketStatus?>(null) }
    var selectedPriority by remember { mutableStateOf<TicketPriority?>(null) }
    var showCreateFlow by remember { mutableStateOf(false) }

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
                    onClick = { showCreateFlow = true },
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
                    onAction = if (RbacPolicy.canCreateTicket(profile)) ({ showCreateFlow = true }) else null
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

    if (showCreateFlow) {
        CreateTicketFlow(
            defaultSector = profile.sector,
            assets = uiState.assets,
            isLoading = uiState.isLoading,
            onDismiss = { showCreateFlow = false },
            onSubmit = { title, desc, category, priority, location, asset, attachments ->
                onCreateTicket(title, desc, category, priority, location, asset, attachments) {
                    showCreateFlow = false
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

private enum class CreateStep(val title: String, val icon: ImageVector, val order: Int) {
    CATEGORY("Categoria", Icons.Filled.Settings, 1),
    DESCRIPTION("Descrição", Icons.Filled.Description, 2),
    LOCATION("Localização", Icons.Filled.LocationOn, 3),
    EQUIPMENT("Equipamento", Icons.Filled.Computer, 4),
    ATTACHMENTS("Anexos", Icons.Filled.AttachFile, 5),
    REVIEW("Revisão", Icons.Filled.CheckCircle, 6);

    companion object {
        val ordered = values().sortedBy { it.order }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTicketFlow(
    defaultSector: String,
    assets: List<Asset>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, TicketCategory, TicketPriority, String, Asset?, List<TicketAttachment>) -> Unit
) {
    var currentStep by remember { mutableIntStateOf(0) }
    val steps = CreateStep.ordered

    // Form state
    var selectedCategory by remember { mutableStateOf(TicketCategory.HARDWARE) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(TicketPriority.MEDIA) }
    var sector by remember { mutableStateOf(defaultSector.ifBlank { InstitutionalSector.STI.label }) }
    var room by remember { mutableStateOf("") }
    var otherLocation by remember { mutableStateOf("") }
    var selectedAsset by remember { mutableStateOf<Asset?>(null) }
    var attachments by remember { mutableStateOf<List<TicketAttachment>>(emptyList()) }
    var catExpanded by remember { mutableStateOf(false) }
    var assetExpanded by remember { mutableStateOf(false) }
    var sectorExpanded by remember { mutableStateOf(false) }

    // Photo pickers
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val newAttachment = TicketAttachment(
                id = "temp_${System.currentTimeMillis()}",
                ticketId = "",
                uploadedBy = "",
                fileName = "anexo_${attachments.size + 1}",
                storagePath = "",
                mimeType = "image/jpeg",
                sizeBytes = 0,
                createdAt = ""
            )
            attachments = attachments + newAttachment
        }
    }
    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(7)
    ) { uris ->
        uris.forEach { uri ->
            val newAttachment = TicketAttachment(
                id = "temp_${System.currentTimeMillis()}_${uris.indexOf(uri)}",
                ticketId = "",
                uploadedBy = "",
                fileName = "anexo_${attachments.size + 1}",
                storagePath = "",
                mimeType = "image/jpeg",
                sizeBytes = 0,
                createdAt = ""
            )
            attachments = attachments + newAttachment
        }
    }

    val canGoNext = when (steps[currentStep]) {
        CreateStep.CATEGORY -> true
        CreateStep.DESCRIPTION -> title.trim().length >= 4 && description.trim().length >= 8
        CreateStep.LOCATION -> sector.trim().isNotBlank() && (room.trim().isNotBlank() || otherLocation.trim().isNotBlank())
        CreateStep.EQUIPMENT -> true
        CreateStep.ATTACHMENTS -> true
        CreateStep.REVIEW -> title.trim().length >= 4 && description.trim().length >= 8 && sector.trim().isNotBlank()
    }

    val computedLocation = buildString {
        append(sector.trim())
        if (room.trim().isNotBlank()) {
            append(" - Sala/Ambiente: ${room.trim()}")
        }
        if (otherLocation.trim().isNotBlank()) {
            append(" - ${otherLocation.trim()}")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.material3.DialogProperties(usePlatformDefaultWidth = false),
        title = { StepProgressIndicator(steps = steps, currentStep = currentStep) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .width(560.dp)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (steps[currentStep]) {
                    CreateStep.CATEGORY -> CategoryStep(
                        selectedCategory = selectedCategory,
                        onCategoryChange = { selectedCategory = it },
                        expanded = catExpanded,
                        onExpandedChange = { catExpanded = it }
                    )
                    CreateStep.DESCRIPTION -> DescriptionStep(
                        title = title,
                        onTitleChange = { title = it },
                        description = description,
                        onDescriptionChange = { description = it }
                    )
                    CreateStep.LOCATION -> LocationStep(
                        sector = sector,
                        onSectorChange = { sector = it },
                        room = room,
                        onRoomChange = { room = it },
                        otherLocation = otherLocation,
                        onOtherLocationChange = { otherLocation = it },
                        expanded = sectorExpanded,
                        onExpandedChange = { sectorExpanded = it }
                    )
                    CreateStep.EQUIPMENT -> EquipmentStep(
                        assets = assets,
                        selectedAsset = selectedAsset,
                        onAssetChange = { selectedAsset = it },
                        expanded = assetExpanded,
                        onExpandedChange = { assetExpanded = it }
                    )
                    CreateStep.ATTACHMENTS -> AttachmentsStep(
                        attachments = attachments,
                        onAttachmentsChange = { attachments = it },
                        onPickImage = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        onPickMultiple = { multiPhotoPicker.launch(ActivityResultContracts.PickMultipleVisualMedia(7)) }
                    )
                    CreateStep.REVIEW -> ReviewStep(
                        category = selectedCategory,
                        title = title,
                        description = description,
                        priority = selectedPriority,
                        location = computedLocation,
                        asset = selectedAsset,
                        attachments = attachments,
                        onPriorityChange = { selectedPriority = it }
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (currentStep > 0) {
                    OutlinedButton(
                        onClick = { currentStep-- },
                        modifier = Modifier.weight(1f).testTag("create_prev_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Voltar", fontWeight = FontWeight.Medium)
                    }
                }
                if (currentStep < steps.lastIndex) {
                    Button(
                        onClick = { currentStep++ },
                        enabled = canGoNext && !isLoading,
                        modifier = Modifier.weight(1f).testTag("create_next_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Próximo", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Button(
                        onClick = {
                            onSubmit(title, description, selectedCategory, selectedPriority, computedLocation, selectedAsset, attachments)
                        },
                        enabled = canGoNext && !isLoading,
                        modifier = Modifier.weight(1f).testTag("create_submit_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isLoading) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Confirmar e Enviar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun StepProgressIndicator(steps: List<CreateStep>, currentStep: Int) {
    Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            steps.forEachIndexed { index, step ->
                val isCompleted = index < currentStep
                val isCurrent = index == currentStep
                val isFuture = index > currentStep
                val color = if (isCompleted || isCurrent) BrassGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                val bgColor = if (isCompleted || isCurrent) BrassGold.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCompleted) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = BrassGold, modifier = Modifier.size(20.dp))
                        } else {
                            Text(
                                text = "${step.order}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                color = color,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCurrent) BrassGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                if (index < steps.lastIndex) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .padding(top = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                            val path = androidx.compose.ui.graphics.Path()
                            path.moveTo(0f, size.height / 2)
                            path.lineTo(size.width, size.height / 2)
                            drawPath(
                                path,
                                color = if (index < currentStep) BrassGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                style = androidx.compose.ui.graphics.Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryStep(
    selectedCategory: TicketCategory,
    onCategoryChange: (TicketCategory) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Qual a categoria do problema?",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Selecione a área técnica mais adequada para direcionar seu chamado à equipe correta.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange) {
            OutlinedTextField(
                value = selectedCategory.label,
                onValueChange = {},
                readOnly = true,
                label = { Text("Categoria *") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
                TicketCategory.entries.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        onClick = {
                            onCategoryChange(item)
                            onExpandedChange(false)
                        }
                    )
                }
            }
        }
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Categorias disponíveis", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("Hardware, Software, Rede, Impressoras, Sistemas, Acesso e contas, Telefonia, Outros", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptionStep(
    title: String,
    onTitleChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Descreva o problema",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Seja claro e objetivo. Informe o que acontece, quando começou e o que já tentou.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text("Título do problema * (mín. 4 caracteres)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("new_ticket_title"),
            isError = title.isNotBlank() && title.length < 4,
            supportingText = { if (title.isNotBlank() && title.length < 4) Text("Mínimo 4 caracteres") }
        )
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text("Descrição detalhada * (mín. 8 caracteres)") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("new_ticket_description"),
            isError = description.isNotBlank() && description.length < 8,
            supportingText = { if (description.isNotBlank() && description.length < 8) Text("Mínimo 8 caracteres") }
        )
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dicas para uma boa descrição", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("• O que não está funcionando?\n• Desde quando ocorre?\n• Já tentou reiniciar/verificar cabos?\n• Alguma mensagem de erro?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationStep(
    sector: String,
    onSectorChange: (String) -> Unit,
    room: String,
    onRoomChange: (String) -> Unit,
    otherLocation: String,
    onOtherLocationChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Onde está o problema?",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Informe a localização exata para que a equipe STI encontre o equipamento rapidamente.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange) {
            OutlinedTextField(
                value = sector,
                onValueChange = onSectorChange,
                readOnly = true,
                label = { Text("Setor / Seção *") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
                InstitutionalSector.entries.forEach { sec ->
                    DropdownMenuItem(
                        text = { Text(sec.label) },
                        onClick = {
                            onSectorChange(sec.label)
                            onExpandedChange(false)
                        }
                    )
                }
            }
        }
        OutlinedTextField(
            value = room,
            onValueChange = onRoomChange,
            label = { Text("Sala / Ambiente") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ex: Sala 101, Data Center, Almoxarifado...") }
        )
        OutlinedTextField(
            value = otherLocation,
            onValueChange = onOtherLocationChange,
            label = { Text("Outra localização (se não for sala padrão)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ex: Rack 3, Prateleira B, Mesa da recepção...") }
        )
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Localização obrigatória", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("O banco de dados exige localização. Preencha pelo menos Setor + Sala/Ambiente ou Outra localização.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun EquipmentStep(
    assets: List<Asset>,
    selectedAsset: Asset?,
    onAssetChange: (Asset?) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Equipamento relacionado (opcional)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Se o problema envolve um equipamento específico, selecione-o. Isso ajuda a equipe a identificar o ativo patrimonial.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (assets.isNotEmpty()) {
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange) {
                OutlinedTextField(
                    value = selectedAsset?.let { "${it.patrimonyCode} — ${it.identification}" } ?: "Nenhum equipamento vinculado",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Equipamento") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
                    DropdownMenuItem(
                        text = { Text("Nenhum") },
                        onClick = {
                            onAssetChange(null)
                            onExpandedChange(false)
                        }
                    )
                    assets.forEach { asset ->
                        DropdownMenuItem(
                            text = { Text("${asset.patrimonyCode} — ${asset.identification}") },
                            onClick = {
                                onAssetChange(asset)
                                onExpandedChange(false)
                            }
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = "",
                onValueChange = {},
                readOnly = true,
                label = { Text("Nenhum equipamento cadastrado") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Computer, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Opcional", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("Não obrigue a associação se o chamado não depender de um equipamento específico (ex: dúvida de sistema, acesso, configuração).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentsStep(
    attachments: List<TicketAttachment>,
    onAttachmentsChange: (List<TicketAttachment>) -> Unit,
    onPickImage: () -> Unit,
    onPickMultiple: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Anexos (opcional)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Adicione fotos, prints ou documentos que ajudem a explicar o problema. Limite: 10 MB por arquivo (JPG, PNG, WEBP, PDF).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onPickImage,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Anexar Imagem")
            }
            OutlinedButton(
                onClick = onPickMultiple,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Múltiplos (até 7)")
            }
        }
        if (attachments.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Anexos selecionados (${attachments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    attachments.forEachIndexed { index, att ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(att.fileName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("Imagem ${index + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewStep(
    category: TicketCategory,
    title: String,
    description: String,
    priority: TicketPriority,
    location: String,
    asset: Asset?,
    attachments: List<TicketAttachment>,
    onPriorityChange: (TicketPriority) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Revisar e confirmar",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Confira todos os dados antes de enviar. Após confirmado, o chamado será registrado e a equipe STI será notificada.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ReviewRow("Categoria", category.label)
                ReviewRow("Título", title)
                ReviewRow("Descrição", description.take(100).ifNoMatch { description } + if (description.length > 100) "..." else "")
                ReviewRow("Prioridade", priority.label, priorityColor = ticketPriorityColor(priority))
                ReviewRow("Localização", location)
                ReviewRow("Equipamento", asset?.let { "${it.patrimonyCode} — ${it.identification}" } ?: "Nenhum")
                ReviewRow("Anexos", "${attachments.size} arquivo(s)")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Prioridade:", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TicketPriority.entries.forEach { p ->
                            FilterChip(
                                selected = priority == p,
                                onClick = { onPriorityChange(p) },
                                label = { Text(p.label) }
                            )
                        }
                    }
                }
            }
        }
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = BrassGold.copy(alpha = 0.1f)),
            border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = BrassGold, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pronto para enviar", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = BrassGold)
                        Text("Toque em \"Confirmar e Enviar\" para registrar o chamado. Um protocolo será gerado automaticamente.", style = MaterialTheme.typography.bodySmall, color = BrassGold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(label: String, value: String, priorityColor: Color? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (priorityColor != null) {
            StatusPill(text = value, color = priorityColor)
        } else {
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
    androidx.compose.material3.Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
}