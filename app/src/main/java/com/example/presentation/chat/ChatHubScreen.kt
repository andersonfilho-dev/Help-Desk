package com.example.presentation.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.ClearableSearchField
import com.example.core.designsystem.ConnectivityBanner
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.InstitutionalHeaderBand
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketStatusColor
import com.example.core.format.DateFormatters
import com.example.domain.model.ChatChannelType
import com.example.domain.model.ChatRoom
import com.example.domain.model.ChatRoomStatus
import com.example.domain.model.Ticket
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

enum class ChatHubFilter(val label: String) {
    ALL("Todos"),
    SUPPORT_DESK("Plantão STI"),
    TICKETS("Chamados"),
    STI_TEAM("Equipe STI")
}

@Composable
fun ChatHubScreen(
    uiState: HelpDeskUiState,
    onRefresh: () -> Unit,
    onOpenChatRoom: (String) -> Unit,
    onOpenTicketChat: (String) -> Unit,
    onOpenDefaultStiTeamRoom: () -> Unit,
    onCreateSupportDeskChat: (subject: String, initialMessage: String, onCreated: (ChatRoom) -> Unit) -> Unit,
    onCreateStiTeamChat: (title: String, subtitle: String, onCreated: (ChatRoom) -> Unit) -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val isStaff = RbacPolicy.canAccessStiTeamChat(profile)
    val canCreateSupport = RbacPolicy.canCreateSupportDeskChat(profile)

    var selectedFilter by remember { mutableStateOf(ChatHubFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showNewSupportDialog by remember { mutableStateOf(false) }
    var showNewTeamRoomDialog by remember { mutableStateOf(false) }

    val availableFilters = remember(isStaff) {
        if (isStaff) ChatHubFilter.entries
        else listOf(ChatHubFilter.ALL, ChatHubFilter.SUPPORT_DESK, ChatHubFilter.TICKETS)
    }

    val supportRoomsAll = remember(uiState.chatRooms, profile.id, isStaff) {
        uiState.chatRooms
            .filter {
                it.channelType == ChatChannelType.SUPPORT_DESK &&
                    (isStaff || it.createdBy == profile.id)
            }
            .sortedByDescending { it.lastMessageAt.ifBlank { it.updatedAt } }
    }

    val teamRoomsAll = remember(uiState.chatRooms, isStaff) {
        if (!isStaff) emptyList()
        else uiState.chatRooms
            .filter { it.channelType == ChatChannelType.STI_TEAM }
            .sortedByDescending { it.lastMessageAt.ifBlank { it.updatedAt } }
    }

    val ticketConversationsAll = remember(uiState.tickets, profile) {
        uiState.tickets
            .filter { RbacPolicy.canViewTicket(profile, it) }
            .sortedByDescending { it.updatedAt.ifBlank { it.openedAt } }
    }

    val cleanQuery = searchQuery.trim()
    val supportRooms = remember(supportRoomsAll, cleanQuery) {
        if (cleanQuery.isBlank()) supportRoomsAll
        else supportRoomsAll.filter { room ->
            room.title.contains(cleanQuery, ignoreCase = true) ||
                room.subtitle.contains(cleanQuery, ignoreCase = true) ||
                room.lastMessagePreview.contains(cleanQuery, ignoreCase = true) ||
                room.createdByName.contains(cleanQuery, ignoreCase = true)
        }
    }
    val teamRooms = remember(teamRoomsAll, cleanQuery) {
        if (cleanQuery.isBlank()) teamRoomsAll
        else teamRoomsAll.filter { room ->
            room.title.contains(cleanQuery, ignoreCase = true) ||
                room.subtitle.contains(cleanQuery, ignoreCase = true) ||
                room.lastMessagePreview.contains(cleanQuery, ignoreCase = true)
        }
    }
    val ticketConversations = remember(ticketConversationsAll, cleanQuery) {
        if (cleanQuery.isBlank()) ticketConversationsAll
        else ticketConversationsAll.filter { ticket ->
            ticket.protocol.contains(cleanQuery, ignoreCase = true) ||
                ticket.title.contains(cleanQuery, ignoreCase = true) ||
                ticket.requesterName.contains(cleanQuery, ignoreCase = true) ||
                (ticket.assignedTechnicianName?.contains(cleanQuery, ignoreCase = true) == true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            InstitutionalHeaderBand(
                title = "Central de Chats",
                subtitle = if (isStaff) {
                    "Chamados, Plantão STI direto e sala interna da equipe"
                } else {
                    "Converse em tempo real com a equipe STI e nos seus chamados"
                },
                trailingContent = {
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("chat_hub_refresh_button")) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh),
                            tint = Color.White
                        )
                    }
                }
            )
        }

        item {
            ConnectivityBanner(isOnline = uiState.isOnline, realtimeStatus = uiState.realtimeStatus)
        }

        // Card de destaque conforme o perfil
        item {
            if (isStaff) {
                Card(
                    onClick = onOpenDefaultStiTeamRoom,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, BrassGold.copy(alpha = 0.55f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_open_sti_team_banner")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Filled.Groups,
                                tint = BrassGold,
                                containerSize = 44.dp,
                                iconSize = 24.dp,
                                shape = RoundedCornerShape(13.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sala Interna — Equipe STI",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Canal privado para técnicos e administradores coordenarem plantões e atendimentos.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.80f)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = BrassGold
                            )
                        }
                    }
                }
            } else if (canCreateSupport) {
                Card(
                    onClick = { showNewSupportDialog = true },
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, TechnicalCyan.copy(alpha = 0.45f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_new_support_banner")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Filled.SupportAgent,
                                tint = TechnicalCyan,
                                containerSize = 44.dp,
                                iconSize = 24.dp,
                                shape = RoundedCornerShape(13.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Falar com o Plantão STI",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Tire dúvidas rápidas ou peça orientação direta antes de abrir um chamado.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.80f)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = TechnicalCyan
                            )
                        }
                    }
                }
            }
        }

        // Busca, chips de filtro + Ações de criação
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClearableSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Buscar conversa, protocolo ou atendente...",
                    modifier = Modifier.testTag("chat_hub_search_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableFilters.forEach { filter ->
                        val chipCount = when (filter) {
                            ChatHubFilter.ALL -> supportRooms.size + teamRooms.size + ticketConversations.size
                            ChatHubFilter.SUPPORT_DESK -> supportRooms.size
                            ChatHubFilter.TICKETS -> ticketConversations.size
                            ChatHubFilter.STI_TEAM -> teamRooms.size
                        }
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text("${filter.label} ($chipCount)", maxLines = 1) },
                            modifier = Modifier.testTag("chat_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                if (canCreateSupport || isStaff) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canCreateSupport) {
                            Button(
                                onClick = { showNewSupportDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_create_support_button")
                            ) {
                                Icon(Icons.Filled.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Novo Plantão STI", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (isStaff) {
                            OutlinedButton(
                                onClick = { showNewTeamRoomDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_create_team_button")
                            ) {
                                Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Nova Sala STI", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 1) Salas Internas da Equipe STI (Staff only)
        if (isStaff && (selectedFilter == ChatHubFilter.ALL || selectedFilter == ChatHubFilter.STI_TEAM)) {
            item {
                SectionHeader(
                    title = "Equipe STI (${teamRooms.size})",
                    subtitle = "Conversas privadas da equipe técnica e administrativa",
                    accentColor = BrassGold
                )
            }
            if (teamRooms.isEmpty()) {
                item {
                    Card(
                        onClick = onOpenDefaultStiTeamRoom,
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(icon = Icons.Filled.Groups, tint = BrassGold)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Iniciar Plantão Geral — Equipe STI", fontWeight = FontWeight.Bold)
                                Text(
                                    "Toque para abrir a sala principal da equipe técnica.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(teamRooms, key = { "team_${it.id}" }) { room ->
                    ChatRoomRowCard(
                        room = room,
                        accentColor = BrassGold,
                        onClick = { onOpenChatRoom(room.id) }
                    )
                }
            }
        }

        // 2) Plantão STI (Atendimento Direto)
        if (selectedFilter == ChatHubFilter.ALL || selectedFilter == ChatHubFilter.SUPPORT_DESK) {
            item {
                SectionHeader(
                    title = "Plantão STI (${supportRooms.size})",
                    subtitle = "Atendimentos diretos entre solicitantes e equipe STI",
                    accentColor = TechnicalCyan
                )
            }
            if (supportRooms.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = "Nenhum chat direto no Plantão STI",
                        subtitle = if (isStaff) {
                            "Quando um usuário iniciar um atendimento rápido com a STI, ele aparecerá aqui."
                        } else {
                            "Toque em 'Novo Plantão STI' para conversar diretamente com um técnico."
                        },
                        actionLabel = if (canCreateSupport) "Iniciar Chat com a STI" else null,
                        onAction = if (canCreateSupport) ({ showNewSupportDialog = true }) else null
                    )
                }
            } else {
                items(supportRooms, key = { "support_${it.id}" }) { room ->
                    ChatRoomRowCard(
                        room = room,
                        accentColor = if (room.status == ChatRoomStatus.OPEN) TechnicalCyan else MaterialTheme.colorScheme.outline,
                        onClick = { onOpenChatRoom(room.id) }
                    )
                }
            }
        }

        // 3) Chat dos Chamados (espelhados em tempo real)
        if (selectedFilter == ChatHubFilter.ALL || selectedFilter == ChatHubFilter.TICKETS) {
            item {
                SectionHeader(
                    title = "Conversas de Chamados (${ticketConversations.size})",
                    subtitle = "Toque em um chamado para abrir o chat do atendimento",
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }
            if (ticketConversations.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = "Nenhum chamado disponível",
                        subtitle = "Os chats vinculados aos chamados aparecerão aqui automaticamente."
                    )
                }
            } else {
                items(ticketConversations.take(25), key = { "ticket_chat_${it.id}" }) { ticket ->
                    TicketChatRowCard(
                        ticket = ticket,
                        onClick = { onOpenTicketChat(ticket.id) }
                    )
                }
            }
        }
    }

    if (showNewSupportDialog) {
        NewChatRoomDialog(
            dialogTitle = "Novo Atendimento no Plantão STI",
            subjectLabel = "Assunto ou dúvida",
            subjectPlaceholder = "Ex.: Acesso à rede, impressora, sistema...",
            subtitleOrFirstMessageLabel = "Mensagem inicial (opcional)",
            subtitleOrFirstMessagePlaceholder = "Descreva brevemente como a STI pode ajudar...",
            confirmLabel = "Iniciar Conversa",
            isLoading = uiState.isLoading,
            onDismiss = { showNewSupportDialog = false },
            onConfirm = { subject, message ->
                onCreateSupportDeskChat(subject, message) { created ->
                    showNewSupportDialog = false
                    onOpenChatRoom(created.id)
                }
            }
        )
    }

    if (showNewTeamRoomDialog) {
        NewChatRoomDialog(
            dialogTitle = "Nova Sala Interna — Equipe STI",
            subjectLabel = "Nome da sala",
            subjectPlaceholder = "Ex.: Infraestrutura de Rede, Passagem de Serviço...",
            subtitleOrFirstMessageLabel = "Descrição da sala (opcional)",
            subtitleOrFirstMessagePlaceholder = "Objetivo ou pauta da coordenação...",
            confirmLabel = "Criar Sala STI",
            isLoading = uiState.isLoading,
            onDismiss = { showNewTeamRoomDialog = false },
            onConfirm = { title, subtitle ->
                onCreateStiTeamChat(title, subtitle) { created ->
                    showNewTeamRoomDialog = false
                    onOpenChatRoom(created.id)
                }
            }
        )
    }
}

@Composable
private fun ChatRoomRowCard(
    room: ChatRoom,
    accentColor: Color,
    onClick: () -> Unit
) {
    val isTeam = room.channelType == ChatChannelType.STI_TEAM
    val isOpen = room.status == ChatRoomStatus.OPEN
    AccentStatusCard(
        accentColor = accentColor,
        onClick = onClick,
        modifier = Modifier.testTag("chat_room_card_${room.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(
                icon = if (isTeam) Icons.Filled.Groups else Icons.Filled.Forum,
                tint = accentColor,
                containerSize = 40.dp,
                iconSize = 20.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = room.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                        text = if (isTeam) "Equipe" else room.status.label,
                        color = if (isTeam) BrassGold else if (isOpen) StatusResolved else MaterialTheme.colorScheme.outline
                    )
                }
                if (room.subtitle.isNotBlank()) {
                    Text(
                        text = room.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val preview = if (room.lastMessagePreview.isNotBlank()) {
                    if (room.lastMessageSender.isNotBlank()) "${room.lastMessageSender}: ${room.lastMessagePreview}"
                    else room.lastMessagePreview
                } else {
                    "Toque para enviar a primeira mensagem"
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = room.assignedStaffName?.let { "Atendente: $it" }
                            ?: if (isTeam) "Canal interno STI" else "Aguardando técnico",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val whenLabel = DateFormatters.formatRelative(room.lastMessageAt.ifBlank { room.updatedAt }, fallback = "")
                    val countLabel = if (whenLabel.isNotBlank()) "$whenLabel · ${room.messageCount} msg" else "${room.messageCount} msg"
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun TicketChatRowCard(
    ticket: Ticket,
    onClick: () -> Unit
) {
    val statusColor = ticketStatusColor(ticket.status)
    AccentStatusCard(
        accentColor = statusColor,
        onClick = onClick,
        modifier = Modifier.testTag("ticket_chat_card_${ticket.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(
                icon = Icons.Filled.ConfirmationNumber,
                tint = statusColor,
                containerSize = 40.dp,
                iconSize = 20.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TechnicalCyan
                    )
                    StatusPill(text = ticket.status.label, color = statusColor)
                }
                Text(
                    text = ticket.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${ticket.requesterName} · ${ticket.assignedTechnicianName ?: "Sem técnico atribuído"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Abrir chat do chamado",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun NewChatRoomDialog(
    dialogTitle: String,
    subjectLabel: String,
    subjectPlaceholder: String,
    subtitleOrFirstMessageLabel: String,
    subtitleOrFirstMessagePlaceholder: String,
    confirmLabel: String,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (subject: String, extra: String) -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it.take(100) },
                    label = { Text(subjectLabel) },
                    placeholder = { Text(subjectPlaceholder) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_chat_subject_input")
                )
                OutlinedTextField(
                    value = extra,
                    onValueChange = { extra = it.take(500) },
                    label = { Text(subtitleOrFirstMessageLabel) },
                    placeholder = { Text(subtitleOrFirstMessagePlaceholder) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_chat_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(subject, extra) },
                enabled = subject.trim().length >= 3 && !isLoading,
                modifier = Modifier.testTag("new_chat_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
