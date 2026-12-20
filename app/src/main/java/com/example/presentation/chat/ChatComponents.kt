package com.example.presentation.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.StatusPill
import com.example.domain.model.UserRole
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@Composable
fun ChatMessageBubble(
    senderName: String,
    senderRole: UserRole,
    content: String,
    createdAt: String,
    isMine: Boolean,
    isInternal: Boolean,
    modifier: Modifier = Modifier
) {
    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    }

    val containerColor = when {
        isInternal -> StatusWaiting.copy(alpha = 0.14f)
        isMine -> MaterialTheme.colorScheme.primaryContainer
        senderRole != UserRole.USUARIO -> TechnicalCyan.copy(alpha = 0.10f)
        else -> MaterialTheme.colorScheme.surface
    }

    val borderColor = when {
        isInternal -> StatusWaiting.copy(alpha = 0.55f)
        isMine -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        senderRole != UserRole.USUARIO -> TechnicalCyan.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val timeLabel = formatChatTime(createdAt)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = if (isMine) 2.dp else 1.dp,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMine) "Você" else senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isInternal -> StatusWaiting
                            isMine -> MaterialTheme.colorScheme.onPrimaryContainer
                            senderRole != UserRole.USUARIO -> TechnicalCyan
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (!isMine && senderRole != UserRole.USUARIO) {
                        StatusPill(
                            text = if (senderRole == UserRole.TECNICO) "STI" else senderRole.label,
                            color = if (senderRole == UserRole.SUPERADMIN || senderRole == UserRole.ADMINISTRADOR) {
                                BrassGold
                            } else {
                                TechnicalCyan
                            }
                        )
                    }
                    if (isInternal) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = StatusWaiting,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Interno STI",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = StatusWaiting
                            )
                        }
                    }
                }

                Text(
                    text = content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isMine && !isInternal) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                if (timeLabel.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatComposerBar(
    messageText: String,
    onMessageTextChange: (String) -> Unit,
    onSend: () -> Unit,
    isSending: Boolean,
    enabled: Boolean,
    placeholder: String,
    canToggleInternal: Boolean = false,
    isInternal: Boolean = false,
    onInternalChange: (Boolean) -> Unit = {},
    inputTestTag: String = "chat_message_input",
    sendButtonTestTag: String = "chat_send_button",
    leadingAction: (@Composable () -> Unit)? = null,
    applyWindowInsets: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (applyWindowInsets) {
                    Modifier.navigationBarsPadding().imePadding()
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (canToggleInternal) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Checkbox(
                        checked = isInternal,
                        onCheckedChange = onInternalChange,
                        enabled = enabled
                    )
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = if (isInternal) StatusWaiting else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "Nota interna visível apenas para equipe STI",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isInternal) StatusWaiting else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                leadingAction?.invoke()
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { onMessageTextChange(it.take(1500)) },
                    placeholder = { Text(placeholder) },
                    enabled = enabled && !isSending,
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(inputTestTag)
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = enabled && !isSending && messageText.isNotBlank(),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isInternal) StatusWaiting else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag(sendButtonTestTag)
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Enviar mensagem"
                        )
                    }
                }
            }
        }
    }
}

private fun formatChatTime(iso: String): String {
    val clean = iso.trim()
    if (clean.length >= 16 && clean.contains("T")) {
        val datePart = clean.substring(5, 10).replace("-", "/")
        val timePart = clean.substring(11, 16)
        return "$datePart $timePart"
    }
    return clean.take(16)
}
