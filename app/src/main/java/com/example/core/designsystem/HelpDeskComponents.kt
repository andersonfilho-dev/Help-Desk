package com.example.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.network.RealtimeStatus
import com.example.domain.model.AccountStatus
import com.example.domain.model.AssetStatus
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusClosed
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusOpen
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting

@Composable
fun ConnectivityBanner(
    isOnline: Boolean,
    realtimeStatus: RealtimeStatus,
    modifier: Modifier = Modifier,
    showRealtime: Boolean = true
) {
    val errorColor = MaterialTheme.colorScheme.error
    val bgColor = when {
        !isOnline -> errorColor.copy(alpha = 0.14f)
        !showRealtime -> StatusResolved.copy(alpha = 0.14f)
        realtimeStatus == RealtimeStatus.CONNECTED -> StatusResolved.copy(alpha = 0.14f)
        else -> StatusWaiting.copy(alpha = 0.14f)
    }
    val tint = when {
        !isOnline -> errorColor
        !showRealtime -> StatusResolved
        realtimeStatus == RealtimeStatus.CONNECTED -> StatusResolved
        else -> StatusWaiting
    }
    val label = when {
        !isOnline -> stringResource(R.string.status_offline)
        !showRealtime -> stringResource(R.string.status_network_ready)
        else -> "${stringResource(R.string.status_online)} • ${realtimeStatus.label}"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isOnline) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint
            )
        }
    }
}

@Composable
fun InlineErrorBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.error
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = accent
            )
        }
    }
}

@Composable
fun InlineInfoBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StatusResolved.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StatusResolved.copy(alpha = 0.45f))
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = StatusResolved
        )
    }
}

@Composable
fun SupabaseNotConfiguredCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = BrassGold.copy(alpha = 0.14f)
        ),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = BrassGold,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.supabase_not_configured_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.supabase_not_configured_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ErrorRetryCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = StatusCritical.copy(alpha = 0.1f)),
        border = BorderStroke(1.dp, StatusCritical.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = StatusCritical
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier.testTag("error_retry_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_tickets_1797359977356),
            contentDescription = stringResource(R.string.cd_empty_state),
            modifier = Modifier
                .size(width = 180.dp, height = 132.dp)
                .clip(RoundedCornerShape(18.dp)),
            contentScale = ContentScale.Crop
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    monospace: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = if (monospace) JetBrainsMono else MaterialTheme.typography.labelMedium.fontFamily
                ),
                color = color,
                maxLines = 1
            )
        }
    }
}

fun ticketStatusColor(status: TicketStatus): Color = when (status) {
    TicketStatus.ABERTO -> StatusOpen
    TicketStatus.AGUARDANDO_ATENDIMENTO -> StatusWaiting
    TicketStatus.EM_ANDAMENTO -> StatusInProgress
    TicketStatus.AGUARDANDO_USUARIO, TicketStatus.AGUARDANDO_TERCEIRO -> StatusWaiting
    TicketStatus.RESOLVIDO -> StatusResolved
    TicketStatus.ENCERRADO -> StatusClosed
    TicketStatus.CANCELADO -> StatusCritical
}

fun ticketPriorityColor(priority: TicketPriority): Color = when (priority) {
    TicketPriority.BAIXA -> StatusResolved
    TicketPriority.MEDIA -> StatusOpen
    TicketPriority.ALTA -> StatusWaiting
    TicketPriority.CRITICA -> StatusCritical
}

fun assetStatusColor(status: AssetStatus): Color = when (status) {
    AssetStatus.ATIVO -> StatusResolved
    AssetStatus.EM_MANUTENCAO -> StatusWaiting
    AssetStatus.RESERVA -> StatusInProgress
    AssetStatus.BAIXADO -> StatusClosed
}

fun accountStatusColor(status: AccountStatus): Color = when (status) {
    AccountStatus.APROVADO -> StatusResolved
    AccountStatus.PENDENTE -> StatusWaiting
    AccountStatus.REJEITADO, AccountStatus.SUSPENSO -> StatusCritical
}
