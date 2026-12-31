package com.example.domain.policy

import com.example.core.format.DateFormatters
import com.example.domain.model.Ticket
import com.example.domain.model.TicketPriority

data class TicketAgingBadge(
    val label: String,
    val isUrgent: Boolean
)

object TicketAgingPolicy {
    fun compute(
        ticket: Ticket,
        nowMillis: Long = System.currentTimeMillis()
    ): TicketAgingBadge? {
        if (ticket.status.isClosedOrDone) return null
        val openedAtMs = DateFormatters.parseIsoDate(ticket.openedAt)?.time ?: return null
        val elapsedMs = (nowMillis - openedAtMs).coerceAtLeast(0L)
        val minutes = elapsedMs / 60_000L
        val hours = elapsedMs / 3_600_000L
        val days = elapsedMs / 86_400_000L

        val label = when {
            minutes < 60L -> "Há ${minutes.coerceAtLeast(1L)}min"
            hours < 24L -> "Há ${hours}h"
            else -> "Há ${days}d"
        }

        val highPriorityOverdue = (ticket.priority == TicketPriority.CRITICA || ticket.priority == TicketPriority.ALTA) && hours >= 4L
        val unassignedOverdue = ticket.assignedTechnicianId.isNullOrBlank() && hours >= 12L
        val generalOverdue = hours >= 48L

        return TicketAgingBadge(
            label = label,
            isUrgent = highPriorityOverdue || unassignedOverdue || generalOverdue
        )
    }
}
