package com.example.presentation.tickets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.domain.model.Ticket
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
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
    val candidateTicket = uiState.tickets.firstOrNull { it.id == ticketId }
        ?: uiState.selectedTicket?.takeIf { it.id == ticketId }
    val ticket = candidateTicket?.takeIf { RbacPolicy.canViewTicket(profile, it) }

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
            if (uiState.isLoadingTicketDetail) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(p),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                EmptyStatePanel(
                    title = "Chamado não localizado",
                    subtitle = "Este chamado pode ter sido removido ou não está disponível para o seu perfil.",
                    modifier = Modifier.padding(p)
                )
            }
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

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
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
                AccentStatusCard(
                    accentColor = ticketStatusColor(ticket.status)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(ticket.status.label, ticketStatusColor(ticket.status))
                        StatusPill(ticket.priority.label, ticketPriorityColor(ticket.priority))
                    }
                    Text(ticket.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(ticket.description, style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Solicitante: ${ticket.requesterName} (${ticket.sector})", style = MaterialTheme.typography.bodySmall)
                            Text("Localização: ${ticket.location}", style = MaterialTheme.typography.bodySmall)
                            Text("Técnico: ${ticket.assignedTechnicianName ?: "Não atribuído"}", style = MaterialTheme.typography.bodySmall)
                            if (!ticket.assetLabel.isNullOrBlank()) {
                                Text("Equipamento: ${ticket.assetLabel}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Abertura: ${ticket.openedAt.take(16).replace("T", " ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

            item {
                TicketTimelineCard(
                    ticket = ticket,
                    history = uiState.selectedTicketHistory
                )
            }

            if (RbacPolicy.canAttendTickets(profile)) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SectionHeader(
                                title = "Ações de Atendimento STI",
                                accentColor = BrassGold
                            )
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
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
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
                            SectionHeader(
                                title = "Anexos (${uiState.selectedTicketAttachments.size})",
                                accentColor = TechnicalCyan,
                                modifier = Modifier.weight(1f)
                            )
                            if (RbacPolicy.canCommentOnTicket(profile)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("attach_image_button")
                                    ) {
                                        Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Imagem")
                                    }
                                    OutlinedButton(
                                        onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("attach_pdf_button")
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("PDF")
                                    }
                                }
                            }
                        }
                        if (uiState.selectedTicketAttachments.isEmpty()) {
                            Text(
                                text = "Nenhum anexo vinculado. Limite 10 MB (JPG, PNG, WEBP ou PDF).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.selectedTicketAttachments.forEach { att ->
                                val isPdf = att.fileName.endsWith(".pdf", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconBadge(
                                            icon = if (isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.AttachFile,
                                            tint = if (isPdf) StatusCritical else TechnicalCyan,
                                            containerSize = 32.dp,
                                            iconSize = 16.dp,
                                            shape = RoundedCornerShape(9.dp)
                                        )
                                        Text(
                                            text = att.fileName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${(att.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Comentários (${uiState.selectedTicketComments.size})", fontWeight = FontWeight.SemiBold) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Histórico (${uiState.selectedTicketHistory.size})", fontWeight = FontWeight.SemiBold) }
                        )
                    }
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
                    val commentAccent = when {
                        comment.isInternal -> StatusWaiting
                        comment.authorRole != UserRole.USUARIO -> TechnicalCyan
                        else -> MaterialTheme.colorScheme.primary
                    }
                    AccentStatusCard(
                        accentColor = commentAccent,
                        containerColor = if (comment.isInternal) StatusWaiting.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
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
            } else {
                items(uiState.selectedTicketHistory, key = { it.id }) { entry ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            IconBadge(
                                icon = Icons.Filled.History,
                                tint = TechnicalCyan,
                                containerSize = 32.dp,
                                iconSize = 16.dp,
                                shape = RoundedCornerShape(9.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${entry.action} por ${entry.actorName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                if (!entry.previousValue.isNullOrBlank() || !entry.newValue.isNullOrBlank()) {
                                    Text(
                                        text = "${entry.previousValue.orEmpty()} → ${entry.newValue.orEmpty()}".trim(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = entry.createdAt.take(16).replace("T", " "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
