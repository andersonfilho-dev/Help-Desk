package com.example.presentation.tickets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Stroke
import androidx.compose.ui.platform.testTag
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
import com.example.domain.model.Ticket
import com.example.domain.model.TicketHistoryEntry
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusOpen
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(
    ticketId: String,
    uiState: HelpDeskUiState,
    onLoadDetails: (String) -> Unit,
    onUpdateStatus: (Ticket, TicketStatus, String?) -> Unit,
    onAssignTechnician: (Ticket, String, String) -> Unit,
    onAddComment: (String, String, Boolean) -> Unit,
    onUploadAttachment: (String, Uri) -> Unit,
    onDeleteTicket: (String, () -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val ticket = uiState.tickets.firstOrNull { it.id == ticketId }

    LaunchedEffect(ticketId) {
        onLoadDetails(ticketId)
    }

    if (ticket == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Detalhe do Chamado") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    }
                )
            }
        ) { p ->
            EmptyStatePanel(
                title = "Chamado não localizado",
                subtitle = "Este chamado pode ter sido removido ou não está disponível para o seu perfil.",
                modifier = Modifier.padding(p)
            )
        }
        return
    }

    var selectedTab by remember(ticket.id) { mutableIntStateOf(0) }
    var commentText by remember(ticket.id) { mutableStateOf("") }
    var isInternalComment by remember(ticket.id) { mutableStateOf(false) }
    var solutionText by remember(ticket.id, ticket.solutionApplied) {
        mutableStateOf(ticket.solutionApplied.orEmpty())
    }
    var statusExpanded by remember { mutableStateOf(false) }
    var assignExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUploadAttachment(ticket.id, uri)
        }
    }

    val technicians = remember(uiState.allProfiles) {
        uiState.allProfiles.filter {
            it.role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(ticket.protocol, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono))
                        Text(ticket.category.label, style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (RbacPolicy.canDeleteTicket(profile)) {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.testTag("delete_ticket_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Excluir chamado", tint = StatusCritical)
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(ticket.status.label, ticketStatusColor(ticket.status))
                            StatusPill(ticket.priority.label, ticketPriorityColor(ticket.priority))
                        }
                        Text(ticket.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(ticket.description, style = MaterialTheme.typography.bodyMedium)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Solicitante: ${ticket.requesterName} (${ticket.sector})", style = MaterialTheme.typography.bodySmall)
                                Text("Técnico: ${ticket.assignedTechnicianName ?: "Não atribuído"}", style = MaterialTheme.typography.bodySmall)
                                if (!ticket.assetLabel.isNullOrBlank()) {
                                    Text("Equipamento: ${ticket.assetLabel}", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("Abertura: ${ticket.openedAt.take(16).replace("T", " ")}", style = MaterialTheme.typography.labelSmall)
                                if (!ticket.solutionApplied.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Solução aplicada: ${ticket.solutionApplied}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                }
            }
        }

        // Visual Timeline
        item {
            TicketTimelineCard(
                ticket = ticket,
                history = uiState.selectedTicketHistory,
                currentStatus = ticket.status
            )
        }

        if (RbacPolicy.canAttendTickets(profile)) {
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
                            Text("Ações de Atendimento STI", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ticket.assignedTechnicianId != profile.id) {
                                    Button(
                                        onClick = { onAssignTechnician(ticket, profile.id, profile.displayName) },
                                        modifier = Modifier.weight(1f).testTag("claim_ticket_button")
                                    ) {
                                        Icon(Icons.Filled.Engineering, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Assumir")
                                    }
                                }
                                if (technicians.isNotEmpty()) {
                                    ExposedDropdownMenuBox(
                                        expanded = assignExpanded,
                                        onExpandedChange = { assignExpanded = it },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        OutlinedButton(
                                            onClick = { assignExpanded = true },
                                            modifier = Modifier.menuAnchor().fillMaxWidth()
                                        ) {
                                            Text("Atribuir Técnico", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        ExposedDropdownMenu(expanded = assignExpanded, onDismissRequest = { assignExpanded = false }) {
                                            technicians.forEach { tech ->
                                                DropdownMenuItem(
                                                    text = { Text("${tech.displayName} (${tech.role.label})") },
                                                    onClick = {
                                                        onAssignTechnician(ticket, tech.id, tech.displayName)
                                                        assignExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = solutionText,
                                onValueChange = { solutionText = it },
                                label = { Text("Solução aplicada / Parecer técnico") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )

                            ExposedDropdownMenuBox(expanded = statusExpanded, onExpandedChange = { statusExpanded = it }) {
                                OutlinedTextField(
                                    value = ticket.status.label,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Alterar Status do Chamado") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                                    modifier = Modifier.menuAnchor().fillMaxWidth().testTag("ticket_status_dropdown")
                                )
                                ExposedDropdownMenu(expanded = statusExpanded, onDismissRequest = { statusExpanded = false }) {
                                    TicketStatus.entries.forEach { status ->
                                        DropdownMenuItem(
                                            text = { Text(status.label) },
                                            onClick = {
                                                onUpdateStatus(ticket, status, solutionText.ifBlank { null })
                                                statusExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                            Text(
                                text = "Anexos (${uiState.selectedTicketAttachments.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (RbacPolicy.canCommentOnTicket(profile)) {
                                OutlinedButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.testTag("attach_image_button")
                                ) {
                                    Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Anexar Imagem")
                                }
                            }
                        }
                        if (uiState.selectedTicketAttachments.isEmpty()) {
                            Text(
                                text = "Nenhum anexo vinculado. Limite 10 MB (JPG, PNG, WEBP).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.selectedTicketAttachments.forEach { att ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(att.fileName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("${(att.sizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Comentários (${uiState.selectedTicketComments.size})") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Histórico (${uiState.selectedTicketHistory.size})") }
                    )
                }
            }

            if (selectedTab == 0) {
                if (RbacPolicy.canCommentOnTicket(profile)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = commentText,
                                    onValueChange = { commentText = it },
                                    placeholder = { Text("Adicionar comentário ao chamado...") },
                                    modifier = Modifier.weight(1f).testTag("ticket_comment_input")
                                )
                                IconButton(
                                    onClick = {
                                        onAddComment(ticket.id, commentText, isInternalComment)
                                        commentText = ""
                                    },
                                    enabled = commentText.isNotBlank(),
                                    modifier = Modifier.testTag("ticket_comment_send_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar comentário")
                                }
                            }
                            if (RbacPolicy.canAttendTickets(profile)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = isInternalComment, onCheckedChange = { isInternalComment = it })
                                    Text("Nota interna visível apenas para equipe STI", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                items(uiState.selectedTicketComments, key = { it.id }) { comment ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (comment.isInternal) StatusWaiting.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (comment.isInternal) StatusWaiting.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${comment.authorName} (${comment.authorRole.label})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (comment.isInternal) {
                                    StatusPill("Interno STI", StatusWaiting)
                                }
                            }
                            Text(comment.content, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = comment.createdAt.take(16).replace("T", " "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.selectedTicketHistory, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("${entry.action} por ${entry.actorName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            if (!entry.previousValue.isNullOrBlank() || !entry.newValue.isNullOrBlank()) {
                                Text(
                                    text = "${entry.previousValue.orEmpty()} → ${entry.newValue.orEmpty()}".trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(entry.createdAt.take(16).replace("T", " "), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Excluir Chamado ${ticket.protocol}?") },
            text = { Text("Esta ação é irreversível e será validada pelas políticas administrativas do servidor.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteTicket(ticket.id, onBack)
                    }
                ) {
                    Text("Confirmar Exclusão")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
fun TicketTimelineCard(
    ticket: Ticket,
    history: List<TicketHistoryEntry>,
    currentStatus: TicketStatus
) {
    val timelineSteps = buildList {
        add(TimelineStep(
            status = TicketStatus.ABERTO,
            label = "Chamado recebido",
            description = "Solicitação registrada no sistema",
            icon = Icons.Filled.HelpOutline,
            completedAt = ticket.openedAt
        ))
        add(TimelineStep(
            status = TicketStatus.AGUARDANDO_ATENDIMENTO,
            label = "Aguardando atendimento",
            description = "Na fila da equipe STI",
            icon = Icons.Filled.PlayArrow,
            completedAt = history.firstOrNull { it.newValue == TicketStatus.AGUARDANDO_ATENDIMENTO.label }?.createdAt
        ))
        add(TimelineStep(
            status = TicketStatus.EM_ANDAMENTO,
            label = "Em atendimento",
            description = "Técnico trabalhando na solução",
            icon = Icons.Filled.Engineering,
            completedAt = history.firstOrNull { it.newValue == TicketStatus.EM_ANDAMENTO.label }?.createdAt
        ))
        add(TimelineStep(
            status = TicketStatus.AGUARDANDO_USUARIO,
            label = "Aguardando usuário",
            description = "Precisa de informação do solicitante",
            icon = Icons.Filled.Person,
            completedAt = history.firstOrNull { it.newValue == TicketStatus.AGUARDANDO_USUARIO.label }?.createdAt
        ))
        add(TimelineStep(
            status = TicketStatus.RESOLVIDO,
            label = "Resolvido",
            description = "Problema solucionado",
            icon = Icons.Filled.Check,
            completedAt = history.firstOrNull { it.newValue == TicketStatus.RESOLVIDO.label }?.createdAt ?: ticket.closedAt
        ))
        add(TimelineStep(
            status = TicketStatus.ENCERRADO,
            label = "Encerrado",
            description = "Chamado finalizado",
            icon = Icons.Filled.CheckCircle,
            completedAt = history.firstOrNull { it.newValue == TicketStatus.ENCERRADO.label }?.createdAt
        ))
    }

    val statusOrder = TicketStatus.entries.associateWith { it.ordinal }
    val currentOrder = statusOrder[currentStatus] ?: 0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Acompanhamento do Chamado", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                timelineSteps.forEachIndexed { index, step ->
                    val isCompleted = statusOrder[step.status]!! <= currentOrder && step.completedAt != null
                    val isCurrent = statusOrder[step.status]!! == currentOrder && !currentStatus.isClosedOrDone
                    val isFuture = statusOrder[step.status]!! > currentOrder

                    val stepColor = when {
                        isCompleted -> BrassGold
                        isCurrent -> StatusInProgress
                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    }

                    val bgColor = when {
                        isCompleted -> BrassGold.copy(alpha = 0.1f)
                        isCurrent -> StatusInProgress.copy(alpha = 0.1f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Timeline line and dot
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                // Vertical line
                                if (index < timelineSteps.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height(48.dp)
                                            .padding(top = 12.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val path = Path().apply {
                                                moveTo(size.width / 2, 0f)
                                                lineTo(size.width / 2, size.height)
                                            }
                                            drawPath(
                                                path,
                                                color = if (isCompleted) BrassGold.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                                style = Stroke(width = 2.dp.toPx(), cap = Stroke.Cap.Round)
                                            )
                                        }
                                    }
                                }
                                // Status dot
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isCompleted || isCurrent) 16.dp else 12.dp)
                                            .clip(CircleShape)
                                            .background(stepColor)
                                    ) {
                                        if (isCompleted) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // Step content
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 4.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(32.dp).background(bgColor).clip(CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = step.icon,
                                            contentDescription = null,
                                            tint = stepColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = step.label,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium),
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isCurrent && !currentStatus.isClosedOrDone) {
                                            StatusPill(text = "ETAPA ATUAL", color = StatusInProgress)
                                        }
                                    }
                                }
                                if (step.completedAt != null) {
                                    Text(
                                        text = step.completedAt!.take(16).replace("T", " "),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = step.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class TimelineStep(
    val status: TicketStatus,
    val label: String,
    val description: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val completedAt: String?
)
