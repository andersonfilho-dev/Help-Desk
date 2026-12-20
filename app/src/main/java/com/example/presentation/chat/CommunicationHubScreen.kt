package com.example.presentation.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.ChatRoom
import com.example.presentation.HelpDeskUiState
import com.example.presentation.notifications.NotificationsScreen

enum class CommunicationSegment {
    CHATS,
    ALERTS
}

@Composable
fun CommunicationHubScreen(
    uiState: HelpDeskUiState,
    selectedSegment: CommunicationSegment,
    onSelectSegment: (CommunicationSegment) -> Unit,
    onRefresh: () -> Unit,
    onOpenChatRoom: (String) -> Unit,
    onOpenTicket: (String) -> Unit,
    onOpenDefaultStiTeamRoom: () -> Unit,
    onCreateSupportDeskChat: (String, String, (ChatRoom) -> Unit) -> Unit,
    onCreateStiTeamChat: (String, String, (ChatRoom) -> Unit) -> Unit,
    onMarkNotificationRead: (String) -> Unit,
    onMarkAllNotificationsRead: () -> Unit,
    onClearReadNotifications: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenUpdateMode: () -> Unit,
    onSendAdminNotification: (
        title: String,
        message: String,
        targetScope: String,
        targetUserId: String?,
        onSuccess: () -> Unit
    ) -> Unit
) {
    val chatBadge = uiState.openSupportDeskChatsCount + uiState.unreadChatNotificationsCount
    val alertBadge = uiState.unreadNotificationsCount

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                SegmentedButton(
                    selected = selectedSegment == CommunicationSegment.CHATS,
                    onClick = { onSelectSegment(CommunicationSegment.CHATS) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Forum,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Chats", fontWeight = FontWeight.SemiBold)
                            if (chatBadge > 0) {
                                Badge { Text(chatBadge.coerceAtMost(99).toString()) }
                            }
                        }
                    },
                    modifier = Modifier.testTag("central_segment_chats")
                )
                SegmentedButton(
                    selected = selectedSegment == CommunicationSegment.ALERTS,
                    onClick = { onSelectSegment(CommunicationSegment.ALERTS) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Alertas", fontWeight = FontWeight.SemiBold)
                            if (alertBadge > 0) {
                                Badge { Text(alertBadge.coerceAtMost(99).toString()) }
                            }
                        }
                    },
                    modifier = Modifier.testTag("central_segment_alerts")
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSegment) {
                CommunicationSegment.CHATS -> {
                    ChatHubScreen(
                        uiState = uiState,
                        onRefresh = onRefresh,
                        onOpenChatRoom = onOpenChatRoom,
                        onOpenTicketChat = onOpenTicket,
                        onOpenDefaultStiTeamRoom = onOpenDefaultStiTeamRoom,
                        onCreateSupportDeskChat = onCreateSupportDeskChat,
                        onCreateStiTeamChat = onCreateStiTeamChat
                    )
                }
                CommunicationSegment.ALERTS -> {
                    NotificationsScreen(
                        uiState = uiState,
                        onMarkRead = onMarkNotificationRead,
                        onMarkAllRead = onMarkAllNotificationsRead,
                        onClearRead = onClearReadNotifications,
                        onRefresh = onRefresh,
                        onOpenTicket = onOpenTicket,
                        onOpenChatRoom = onOpenChatRoom,
                        onOpenAdmin = onOpenAdmin,
                        onOpenUpdateMode = onOpenUpdateMode,
                        onSendAdminNotification = onSendAdminNotification
                    )
                }
            }
        }
    }
}
