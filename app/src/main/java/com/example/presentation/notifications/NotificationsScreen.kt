package com.example.presentation.notifications

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.designsystem.AccentStatusCard
import com.example.core.designsystem.ConnectivityBanner
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.InstitutionalHeaderBand
import com.example.core.designsystem.StatusPill
import com.example.core.format.DateFormatters
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationClassifier
import com.example.core.notifications.NotificationDestination
import com.example.domain.model.AppNotification
import com.example.domain.model.UserProfile
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

private enum class NotificationFilter(val label: String) {
    ALL("Todas"),
    UNREAD("Não lidas"),
    ADMIN("Administração"),
    TICKETS("Chamados"),
    ACCOUNT("Conta / Avisos")
}

private enum class AnnouncementScope(val apiValue: String, val label: String) {
    ALL("ALL", "Todos os aprovados"),
    STAFF("STAFF", "Equipe STI (Técnicos e ADMs)"),
    ADMINS("ADMINS", "Somente Administradores"),
    USERS("USERS", "Somente Usuários"),
    USER("USER", "Usuário específico")
}

@Composable
fun NotificationsScreen(
    uiState: HelpDeskUiState,
    embeddedInCentral: Boolean = false,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onClearRead: () -> Unit,
    onRefresh: () -> Unit = {},
    onOpenTicket: (String) -> Unit,
    onOpenChatRoom: (String) -> Unit = {},
    onOpenAdmin: () -> Unit,
    onOpenUpdateMode: () -> Unit,
    onSendAdminNotification: (
        title: String,
        message: String,
        targetScope: String,
        targetUserId: String?,
        onSuccess: () -> Unit
    ) -> Unit,
    onSendTestNotification: () -> Unit = {},
    onNotificationPermissionChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val profile = uiState.currentProfile
    val canSendBroadcast = RbacPolicy.canSendBroadcastNotification(profile)
    val isStaff = RbacPolicy.canAttendTickets(profile)

    var selectedFilter by remember { mutableStateOf(NotificationFilter.ALL) }
    var showAnnouncementDialog by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        onNotificationPermissionChanged()
    }
    val showNotifWarning = !hasNotifPermission || !uiState.notificationsEnabled || uiState.notificationChannelBlocked

    val filteredNotifications = remember(uiState.notifications, selectedFilter) {
        uiState.notifications.filter { notif ->
            when (selectedFilter) {
                NotificationFilter.ALL -> true
                NotificationFilter.UNREAD -> !notif.isRead
                NotificationFilter.ADMIN -> NotificationClassifier.categoryOf(notif.eventType) == NotificationCategory.ADMIN
                NotificationFilter.TICKETS -> NotificationClassifier.categoryOf(notif.eventType) == NotificationCategory.TICKETS
                NotificationFilter.ACCOUNT -> NotificationClassifier.categoryOf(notif.eventType) == NotificationCategory.ACCOUNT
            }
        }
    }

    val hasReadNotifications = remember(uiState.notifications) {
        uiState.notifications.any { it.isRead }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!embeddedInCentral) {
                    InstitutionalHeaderBand(
                        title = "Notificações e Alertas",
                        subtitle = if (uiState.unreadNotificationsCount > 0) {
                            "${uiState.unreadNotificationsCount} alerta(s) aguardando leitura"
                        } else {
                            "Tudo em dia com as atualizações do 4º DSup"
                        },
                        badgeText = "CENTRAL PUSH • FCM",
                        badgeColor = TechnicalCyan,
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (uiState.unreadNotificationsCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = TechnicalCyan.copy(alpha = 0.22f),
                                        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.45f))
                                    ) {
                                        IconButton(
                                            onClick = onMarkAllRead,
                                            modifier = Modifier.testTag("mark_all_read_button")
                                        ) {
                                            Icon(Icons.Filled.DoneAll, contentDescription = "Marcar todas como lidas", tint = Color.White)
                                        }
                                    }
                                }
                                if (hasReadNotifications) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                                    ) {
                                        IconButton(
                                            onClick = onClearRead,
                                            modifier = Modifier.testTag("clear_read_notifications_button")
                                        ) {
                                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Limpar notificações lidas", tint = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    )
                } else if (uiState.unreadNotificationsCount > 0 || hasReadNotifications) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (uiState.unreadNotificationsCount > 0) {
                                "${uiState.unreadNotificationsCount} não lido(s)"
                            } else {
                                "Alertas em dia"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (uiState.unreadNotificationsCount > 0) {
                                TextButton(
                                    onClick = onMarkAllRead,
                                    modifier = Modifier.testTag("mark_all_read_button")
                                ) {
                                    Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Marcar lidas", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (hasReadNotifications) {
                                TextButton(
                                    onClick = onClearRead,
                                    modifier = Modifier.testTag("clear_read_notifications_button")
                                ) {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Limpar lidas", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                if (showNotifWarning) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("notifications_disabled_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uiState.notificationChannelBlocked && hasNotifPermission && uiState.notificationsEnabled) {
                                            "Canal de alertas silenciado"
                                        } else {
                                            "Notificações desativadas no Android"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Para receber alertas de chamados e chats mesmo com o aplicativo fechado, ative a permissão e libere os canais em Configurações.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    Button(
                                        onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("request_notification_permission_button")
                                    ) {
                                        Text("Ativar")
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            }
                                        } else {
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                        }
                                        runCatching { context.startActivity(intent) }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("open_android_notification_settings_button")
                                ) {
                                    Text("Configurações")
                                }
                            }
                        }
                    }
                }

                // Compact live alert test bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusColor = when {
                        !showNotifWarning && uiState.isOnline -> StatusResolved
                        !uiState.isOnline -> StatusWaiting
                        else -> StatusCritical
                    }
                    StatusPill(
                        text = when {
                            !uiState.isOnline -> "Sem conexão"
                            showNotifWarning -> "Alertas restritos"
                            else -> "Alertas ativos • Tempo real"
                        },
                        color = statusColor
                    )
                    TextButton(
                        onClick = onSendTestNotification,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("test_notification_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(" Testar alerta", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filters = buildList {
                        add(NotificationFilter.ALL)
                        add(NotificationFilter.UNREAD)
                        if (isStaff) add(NotificationFilter.ADMIN)
                        add(NotificationFilter.TICKETS)
                        add(NotificationFilter.ACCOUNT)
                    }
                    filters.forEach { filter ->
                        val chipLabel = if (filter == NotificationFilter.UNREAD && uiState.unreadNotificationsCount > 0) {
                            "${filter.label} (${uiState.unreadNotificationsCount})"
                        } else {
                            filter.label
                        }
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(chipLabel) },
                            modifier = Modifier.testTag("notif_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            if (filteredNotifications.isEmpty()) {
                EmptyStatePanel(
                    title = if (selectedFilter == NotificationFilter.ALL) {
                        "Nenhuma notificação no momento"
                    } else {
                        "Sem alertas neste filtro"
                    },
                    subtitle = if (isStaff) {
                        "Novos cadastros pendentes, chamados abertos, respostas de solicitantes e comunicados aparecerão aqui em tempo real."
                    } else {
                        "Aprovações de conta, atribuições de técnico, respostas da STI e mudanças de status aparecerão aqui em tempo real."
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = if (canSendBroadcast) 88.dp else 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredNotifications, key = { it.id }) { notif ->
                        NotificationItemCard(
                            notif = notif,
                            onClick = {
                                if (!notif.isRead) onMarkRead(notif.id)
                                when (val dest = NotificationClassifier.destinationFor(notif)) {
                                    NotificationDestination.AdminPanel -> onOpenAdmin()
                                    NotificationDestination.AppUpdate -> onOpenUpdateMode()
                                    is NotificationDestination.TicketDetail -> onOpenTicket(dest.ticketId)
                                    is NotificationDestination.ChatRoom -> onOpenChatRoom(dest.roomId)
                                    NotificationDestination.NotificationsCenter,
                                    NotificationDestination.None -> Unit
                                }
                            }
                        )
                    }
                }
            }
        }

        if (canSendBroadcast) {
            ExtendedFloatingActionButton(
                onClick = { showAnnouncementDialog = true },
                icon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                text = { Text("Enviar Aviso") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("send_admin_notification_fab")
            )
        }
    }

    if (showAnnouncementDialog && canSendBroadcast) {
        SendAnnouncementDialog(
            profiles = uiState.allProfiles,
            isLoading = uiState.isLoading,
            onDismiss = { showAnnouncementDialog = false },
            onSend = { title, message, scope, targetUserId ->
                onSendAdminNotification(title, message, scope.apiValue, targetUserId) {
                    showAnnouncementDialog = false
                }
            }
        )
    }
}

@Composable
private fun NotificationItemCard(
    notif: AppNotification,
    onClick: () -> Unit
) {
    val accent = accentColorFor(notif.eventType)
    val icon = iconFor(notif.eventType)
    val badge = NotificationClassifier.badgeLabel(notif.eventType)
    val destination = NotificationClassifier.destinationFor(notif)

    AccentStatusCard(
        accentColor = if (notif.isRead) MaterialTheme.colorScheme.outlineVariant else accent,
        onClick = onClick,
        containerColor = if (notif.isRead) MaterialTheme.colorScheme.surface else accent.copy(alpha = 0.08f),
        modifier = Modifier.testTag("notification_card_${notif.id}")
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            IconBadge(
                icon = icon,
                tint = if (notif.isRead) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                containerSize = 40.dp,
                iconSize = 20.dp,
                shape = RoundedCornerShape(12.dp),
                contentDescription = badge
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = notif.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = if (notif.isRead) badge else "Novo • $badge",
                        color = if (notif.isRead) MaterialTheme.colorScheme.onSurfaceVariant else accent
                    )
                }
                Text(
                    text = notif.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = DateFormatters.formatRelative(notif.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (destination != NotificationDestination.None && destination != NotificationDestination.NotificationsCenter) {
                        val actionLabel = when (destination) {
                            NotificationDestination.AdminPanel -> "Abrir painel →"
                            NotificationDestination.AppUpdate -> "Modo de atualização →"
                            is NotificationDestination.TicketDetail -> "Abrir chamado →"
                            is NotificationDestination.ChatRoom -> "Abrir chat →"
                            NotificationDestination.NotificationsCenter,
                            NotificationDestination.None -> ""
                        }
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SendAnnouncementDialog(
    profiles: List<UserProfile>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSend: (title: String, message: String, scope: AnnouncementScope, targetUserId: String?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var selectedScope by remember { mutableStateOf(AnnouncementScope.ALL) }
    var selectedUserId by remember { mutableStateOf<String?>(null) }

    val canSubmit = !isLoading &&
        title.trim().length >= 3 &&
        message.trim().length >= 3 &&
        (selectedScope != AnnouncementScope.USER || !selectedUserId.isNullOrBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enviar Comunicado STI") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Destinatários",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                AnnouncementScope.entries.forEach { scope ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedScope = scope },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedScope == scope,
                            onClick = { selectedScope = scope }
                        )
                        Text(scope.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (selectedScope == AnnouncementScope.USER) {
                    Text(
                        text = "Selecione o usuário:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    profiles.forEach { user ->
                        FilterChip(
                            selected = selectedUserId == user.id,
                            onClick = { selectedUserId = user.id },
                            label = { Text("${user.displayName} (${user.role.label})") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Título do aviso") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("announcement_title_input")
                )

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it.take(500) },
                    label = { Text("Mensagem") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("announcement_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSend(
                        title.trim(),
                        message.trim(),
                        selectedScope,
                        if (selectedScope == AnnouncementScope.USER) selectedUserId else null
                    )
                },
                enabled = canSubmit,
                modifier = Modifier.testTag("confirm_send_announcement_button")
            ) {
                Text("Enviar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

private fun iconFor(eventType: String): ImageVector = when (eventType.trim().uppercase()) {
    "APP_UPDATE" -> Icons.Filled.SystemUpdate
    "NEW_REGISTRATION" -> Icons.Filled.PersonAdd
    "TICKET_CREATED", "TICKET_ASSIGNED", "TICKET_STATUS_CHANGED", "TICKET_COMMENT", "TICKET_USER_REPLY", "TICKET_INTERNAL_NOTE" ->
        Icons.Filled.ConfirmationNumber
    "ADMIN_ANNOUNCEMENT" -> Icons.Filled.Campaign
    "ACCOUNT_APPROVED", "APPROVE", "REACTIVATE" -> Icons.Filled.VerifiedUser
    "ACCOUNT_REJECTED", "REJECT", "ACCOUNT_SUSPENDED", "SUSPEND", "ROLE_CHANGED", "CHANGE_ROLE", "DEVICE_REVOKED", "REVOKE_DEVICE" ->
        Icons.Filled.Security
    else -> Icons.Filled.Notifications
}

private fun accentColorFor(eventType: String): Color = when (eventType.trim().uppercase()) {
    "APP_UPDATE" -> BrassGold
    "NEW_REGISTRATION", "ADMIN_ANNOUNCEMENT", "TICKET_USER_REPLY" -> StatusWaiting
    "ACCOUNT_REJECTED", "REJECT", "ACCOUNT_SUSPENDED", "SUSPEND", "DEVICE_REVOKED", "REVOKE_DEVICE" -> StatusCritical
    "ACCOUNT_APPROVED", "APPROVE", "REACTIVATE" -> StatusResolved
    else -> TechnicalCyan
}
