package com.example.presentation.tickets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.format.DateFormatters
import com.example.domain.model.Ticket
import com.example.domain.model.TicketHistoryEntry
import com.example.domain.model.TicketStatus
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

enum class TimelineStepState {
    COMPLETED,
    CURRENT,
    UPCOMING
}

data class TicketTimelineStep(
    val id: String,
    val title: String,
    val subtitle: String?,
    val timestamp: String?,
    val state: TimelineStepState
)

object TicketTimelineBuilder {
    fun build(ticket: Ticket, history: List<TicketHistoryEntry>): List<TicketTimelineStep> {
        val chronological = history.sortedBy { it.createdAt }
        val steps = mutableListOf<TicketTimelineStep>()

        fun findTimestampForStatus(status: TicketStatus): String? =
            chronological.lastOrNull {
                it.newValue.equals(status.label, ignoreCase = true) ||
                    it.newValue.equals(status.apiValue, ignoreCase = true)
            }?.createdAt

        val assignedEvent = chronological.lastOrNull {
            it.action.contains("atribu", ignoreCase = true)
        }
        val hasTechnician = !ticket.assignedTechnicianName.isNullOrBlank() || assignedEvent != null
        val waitingUserEvent = findTimestampForStatus(TicketStatus.AGUARDANDO_USUARIO)
        val inProgressEvent = findTimestampForStatus(TicketStatus.EM_ANDAMENTO)
        val resolvedEvent = findTimestampForStatus(TicketStatus.RESOLVIDO)
        val closedEvent = findTimestampForStatus(TicketStatus.ENCERRADO) ?: ticket.closedAt
        val canceledEvent = findTimestampForStatus(TicketStatus.CANCELADO) ?: ticket.closedAt

        val isOpenStage = ticket.status == TicketStatus.ABERTO || ticket.status == TicketStatus.AGUARDANDO_ATENDIMENTO
        val isInProgress = ticket.status == TicketStatus.EM_ANDAMENTO || ticket.status == TicketStatus.AGUARDANDO_TERCEIRO
        val isWaitingUser = ticket.status == TicketStatus.AGUARDANDO_USUARIO
        val isResolved = ticket.status == TicketStatus.RESOLVIDO
        val isClosed = ticket.status == TicketStatus.ENCERRADO
        val isCanceled = ticket.status == TicketStatus.CANCELADO

        // 1. Chamado recebido (always happened)
        steps.add(
            TicketTimelineStep(
                id = "received",
                title = "Chamado recebido",
                subtitle = "Protocolo ${ticket.protocol} registrado no sistema",
                timestamp = ticket.openedAt.ifBlank { chronological.firstOrNull()?.createdAt },
                state = TimelineStepState.COMPLETED
            )
        )

        if (isCanceled) {
            steps.add(
                TicketTimelineStep(
                    id = "canceled",
                    title = "Chamado cancelado",
                    subtitle = "Atendimento encerrado por cancelamento",
                    timestamp = canceledEvent,
                    state = TimelineStepState.CURRENT
                )
            )
            return steps
        }

        // 2. Aguardando atendimento
        steps.add(
            TicketTimelineStep(
                id = "waiting_queue",
                title = "Aguardando atendimento",
                subtitle = if (isOpenStage && !hasTechnician) "Na fila da equipe STI" else "Recebido pela equipe técnica",
                timestamp = findTimestampForStatus(TicketStatus.AGUARDANDO_ATENDIMENTO),
                state = if (isOpenStage && !hasTechnician) TimelineStepState.CURRENT else TimelineStepState.COMPLETED
            )
        )

        // 3. Técnico atribuído
        val techState = when {
            hasTechnician && isOpenStage -> TimelineStepState.CURRENT
            hasTechnician -> TimelineStepState.COMPLETED
            isResolved || isClosed -> TimelineStepState.COMPLETED
            else -> TimelineStepState.UPCOMING
        }
        steps.add(
            TicketTimelineStep(
                id = "assigned",
                title = "Técnico atribuído",
                subtitle = ticket.assignedTechnicianName?.let { "Responsável: $it" }
                    ?: assignedEvent?.newValue?.let { "Responsável: $it" }
                    ?: "Aguardando definição de técnico",
                timestamp = assignedEvent?.createdAt,
                state = techState
            )
        )

        // 4. Em atendimento
        val progressState = when {
            isInProgress -> TimelineStepState.CURRENT
            isWaitingUser || isResolved || isClosed -> TimelineStepState.COMPLETED
            else -> TimelineStepState.UPCOMING
        }
        steps.add(
            TicketTimelineStep(
                id = "in_progress",
                title = "Em atendimento",
                subtitle = when {
                    ticket.status == TicketStatus.AGUARDANDO_TERCEIRO -> "Aguardando apoio de terceiro"
                    isInProgress -> "Equipe STI trabalhando no chamado"
                    progressState == TimelineStepState.COMPLETED -> "Diagnóstico e atendimento executados"
                    else -> "Será iniciado pelo técnico responsável"
                },
                timestamp = inProgressEvent,
                state = progressState
            )
        )

        // 5. Aguardando usuário (ONLY when applicable in current status or real history!)
        if (isWaitingUser || waitingUserEvent != null) {
            steps.add(
                TicketTimelineStep(
                    id = "waiting_user",
                    title = "Aguardando usuário",
                    subtitle = if (isWaitingUser) {
                        "A equipe STI aguarda sua resposta ou confirmação nos comentários"
                    } else {
                        "Informações complementares solicitadas durante o atendimento"
                    },
                    timestamp = waitingUserEvent,
                    state = if (isWaitingUser) TimelineStepState.CURRENT else TimelineStepState.COMPLETED
                )
            )
        }

        // 6. Resolvido
        val resolvedState = when {
            isResolved -> TimelineStepState.CURRENT
            isClosed -> TimelineStepState.COMPLETED
            else -> TimelineStepState.UPCOMING
        }
        steps.add(
            TicketTimelineStep(
                id = "resolved",
                title = "Resolvido",
                subtitle = if (isResolved || isClosed) {
                    ticket.solutionApplied?.takeIf { it.isNotBlank() } ?: "Solução técnica concluída"
                } else {
                    "Após conclusão da equipe STI"
                },
                timestamp = resolvedEvent ?: if (isResolved) ticket.closedAt else null,
                state = resolvedState
            )
        )

        // 7. Encerrado
        steps.add(
            TicketTimelineStep(
                id = "closed",
                title = "Encerrado",
                subtitle = if (isClosed) "Atendimento finalizado" else "Aguardando encerramento definitivo",
                timestamp = if (isClosed) closedEvent else null,
                state = if (isClosed) TimelineStepState.COMPLETED else TimelineStepState.UPCOMING
            )
        )

        return steps
    }
}

@Composable
fun TicketTimelineCard(
    ticket: Ticket,
    history: List<TicketHistoryEntry>,
    modifier: Modifier = Modifier
) {
    val steps = remember(ticket, history) {
        TicketTimelineBuilder.build(ticket, history)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ticket_timeline_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Linha do Tempo do Atendimento",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            steps.forEachIndexed { index, step ->
                val isLast = index == steps.lastIndex
                val dotColor = when {
                    step.id == "canceled" -> StatusCritical
                    step.id == "waiting_user" && step.state == TimelineStepState.CURRENT -> StatusWaiting
                    step.state == TimelineStepState.COMPLETED -> StatusResolved
                    step.state == TimelineStepState.CURRENT -> TechnicalCyan
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    when (step.state) {
                                        TimelineStepState.UPCOMING -> dotColor.copy(alpha = 0.2f)
                                        else -> dotColor
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when (step.state) {
                                TimelineStepState.COMPLETED -> Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                TimelineStepState.CURRENT -> Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                TimelineStepState.UPCOMING -> Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        }
                        if (!isLast) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(34.dp)
                                    .background(
                                        if (step.state == TimelineStepState.COMPLETED) {
                                            StatusResolved.copy(alpha = 0.5f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        }
                                    )
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = if (isLast) 0.dp else 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (step.state == TimelineStepState.UPCOMING) FontWeight.Normal else FontWeight.Bold,
                                color = if (step.state == TimelineStepState.UPCOMING) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            if (!step.timestamp.isNullOrBlank()) {
                                Text(
                                    text = DateFormatters.formatDateTime(step.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (step.state == TimelineStepState.CURRENT) StatusInProgress else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!step.subtitle.isNullOrBlank()) {
                            Text(
                                text = step.subtitle,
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
