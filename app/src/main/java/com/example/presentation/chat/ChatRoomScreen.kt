package com.example.presentation.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.example.domain.model.ChatChannelType
import com.example.domain.model.ChatRoom
import com.example.domain.model.ChatRoomStatus
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    roomId: String,
    uiState: HelpDeskUiState,
    onLoadRoom: (String, Boolean) -> Unit,
    onClearRoom: () -> Unit,
    onSendMessage: (roomId: String, content: String, isInternal: Boolean) -> Unit,
    onToggleStatus: (ChatRoom) -> Unit,
    onAssignToMe: (ChatRoom) -> Unit,
    onBack: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val isStaff = RbacPolicy.canAccessStiTeamChat(profile)
    val room = uiState.selectedChatRoom?.takeIf { it.id == roomId }
        ?: uiState.chatRooms.firstOrNull { it.id == roomId }
    val messages = uiState.selectedChatMessages.filter { it.roomId == roomId }

    var draft by remember { mutableStateOf("") }
    var isInternalNote by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(roomId) {
        onLoadRoom(roomId, false)
    }

    DisposableEffect(roomId) {
        onDispose { onClearRoom() }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val isRoomOpen = room?.status != ChatRoomStatus.CLOSED
    val canSend = RbacPolicy.canSendChatMessage(profile) && isRoomOpen

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = room?.title ?: "Carregando conversa...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold
                        )
                        if (room != null) {
                            Text(
                                text = when (room.channelType) {
                                    ChatChannelType.STI_TEAM -> "Sala Interna • Equipe STI"
                                    ChatChannelType.SUPPORT_DESK -> room.assignedStaffName?.let {
                                        "Plantão STI • Atendente: $it"
                                    } ?: "Plantão STI • ${room.createdByName}"
                                    ChatChannelType.TICKET -> "Chat do Chamado"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_room_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(onClick = { onLoadRoom(roomId, false) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                    }
                }
            )
        },
        bottomBar = {
            if (room != null) {
                if (!isRoomOpen) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Conversa encerrada. ${if (isStaff) "Reabra acima caso precise continuar." else "Abra um novo atendimento no Plantão STI se precisar."}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else if (RbacPolicy.canSendChatMessage(profile)) {
                    ChatComposerBar(
                        messageText = draft,
                        onMessageTextChange = { draft = it },
                        onSend = {
                            onSendMessage(roomId, draft, isInternalNote)
                            draft = ""
                        },
                        isSending = uiState.isSendingChatMessage,
                        enabled = canSend,
                        placeholder = if (room.channelType == ChatChannelType.STI_TEAM) {
                            "Mensagem para a equipe STI..."
                        } else {
                            "Digite sua mensagem..."
                        },
                        canToggleInternal = isStaff && room.channelType == ChatChannelType.SUPPORT_DESK,
                        isInternal = isInternalNote,
                        onInternalChange = { isInternalNote = it },
                        applyWindowInsets = false,
                        modifier = Modifier.imePadding(),
                        inputTestTag = "chat_room_message_input",
                        sendButtonTestTag = "chat_room_send_button"
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            if (room != null) {
                val canManageStatus = isStaff || room.createdBy == profile.id
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(
                                text = room.channelType.label,
                                color = if (room.channelType == ChatChannelType.STI_TEAM) BrassGold else TechnicalCyan
                            )
                            StatusPill(
                                text = room.status.label,
                                color = if (room.status == ChatRoomStatus.OPEN) StatusResolved else StatusWaiting
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isStaff && room.channelType == ChatChannelType.SUPPORT_DESK && room.assignedStaffId != profile.id) {
                                OutlinedButton(
                                    onClick = { onAssignToMe(room) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("chat_assign_me_button")
                                ) {
                                    Icon(Icons.Filled.Engineering, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Assumir", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (canManageStatus && room.channelType == ChatChannelType.SUPPORT_DESK) {
                                OutlinedButton(
                                    onClick = { onToggleStatus(room) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("chat_toggle_status_button")
                                ) {
                                    Icon(
                                        imageVector = if (isRoomOpen) Icons.Filled.CheckCircle else Icons.Filled.LockOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isRoomOpen) "Encerrar" else "Reabrir",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (uiState.isLoadingChatMessages && messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        EmptyStatePanel(
                            title = "Conversa pronta",
                            subtitle = "Envie uma mensagem abaixo para iniciar o atendimento em tempo real."
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            ChatMessageBubble(
                                senderName = msg.senderName,
                                senderRole = msg.senderRole,
                                content = msg.content,
                                createdAt = msg.createdAt,
                                isMine = msg.senderId == profile.id,
                                isInternal = msg.isInternal
                            )
                        }
                    }
                }
            }
        }
    }
}
