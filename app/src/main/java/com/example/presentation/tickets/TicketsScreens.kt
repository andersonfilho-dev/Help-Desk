package com.example.presentation.tickets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.designsystem.ticketStatusColor
import com.example.domain.model.Ticket
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketStatus
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TechnicalCyan

enum class TicketFilterBucket(val label: String) {
    ALL("Todos"),
    OPEN("Abertos"),
    IN_PROGRESS("Em andamento"),
    WAITING("Aguardando"),
    RESOLVED("Resolvidos"),
    CLOSED("Encerrados");

    fun matches(status: TicketStatus): Boolean = when (this) {
        ALL -> true
        OPEN -> status == TicketStatus.ABERTO || status == TicketStatus.AGUARDANDO_ATENDIMENTO
        IN_PROGRESS -> status == TicketStatus.EM_ANDAMENTO
        WAITING -> status == TicketStatus.AGUARDANDO_USUARIO || status == TicketStatus.AGUARDANDO_TERCEIRO
        RESOLVED -> status == TicketStatus.RESOLVIDO
        CLOSED -> status == TicketStatus.ENCERRADO || status == TicketStatus.CANCELADO
    }
}

@Composable
fun TicketsListScreen(
    uiState: HelpDeskUiState,
    initialFilterBucket: TicketFilterBucket? = null,
    onConsumeInitialFilter: () -> Unit = {},
    onSelectTicket: (String) -> Unit,
    onOpenCreateWizard: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val isStandardUser = RbacPolicy.isStandardUser(profile)

    var searchQuery by remember { mutableStateOf("") }
    var selectedBucket by remember { mutableStateOf(initialFilterBucket ?: TicketFilterBucket.ALL) }
    var selectedPriority by remember { mutableStateOf<TicketPriority?>(null) }

    LaunchedEffect(initialFilterBucket) {
        if (initialFilterBucket != null) {
            selectedBucket = initialFilterBucket
            onConsumeInitialFilter()
        }
    }

    val visibleTickets = remember(uiState.tickets, profile.id, isStandardUser) {
        if (isStandardUser) {
            uiState.tickets.filter { it.requesterId == profile.id }
        } else {
            uiState.tickets
        }
    }

    val filtered = remember(visibleTickets, searchQuery, selectedBucket, selectedPriority) {
        visibleTickets.filter { t ->
            val matchesQuery = searchQuery.isBlank() ||
                t.protocol.contains(searchQuery, ignoreCase = true) ||
                t.title.contains(searchQuery, ignoreCase = true) ||
                t.sector.contains(searchQuery, ignoreCase = true) ||
                t.location.contains(searchQuery, ignoreCase = true) ||
                t.requesterName.contains(searchQuery, ignoreCase = true) ||
                t.requesterRank.code.contains(searchQuery, ignoreCase = true)
            val matchesBucket = selectedBucket.matches(t.status)
            val matchesPriority = selectedPriority == null || t.priority == selectedPriority
            matchesQuery && matchesBucket && matchesPriority
        }
    }

    Scaffold(
        floatingActionButton = {
            if (RbacPolicy.canCreateTicket(profile)) {
                FloatingActionButton(
                    onClick = onOpenCreateWizard,
                    modifier = Modifier.testTag("create_ticket_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_create_ticket))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isStandardUser) "Meus Chamados" else "Central de Chamados",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (isStandardUser) "Buscar por protocolo ou título..."
                            else "Buscar por protocolo, título, setor ou solicitante..."
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tickets_search_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TicketFilterBucket.entries.forEach { bucket ->
                        val count = visibleTickets.count { bucket.matches(it.status) }
                        FilterChip(
                            selected = selectedBucket == bucket,
                            onClick = { selectedBucket = bucket },
                            label = { Text("${bucket.label} ($count)") },
                            modifier = Modifier.testTag("ticket_filter_${bucket.name.lowercase()}")
                        )
                    }
                }
                if (!isStandardUser) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TicketPriority.entries.forEach { prio ->
                            FilterChip(
                                selected = selectedPriority == prio,
                                onClick = { selectedPriority = if (selectedPriority == prio) null else prio },
                                label = { Text("Prioridade: ${prio.label}") }
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    title = "Nenhum chamado encontrado",
                    subtitle = if (selectedBucket == TicketFilterBucket.ALL && searchQuery.isBlank()) {
                        "Você ainda não possui chamados registrados. Abra um novo chamado para a equipe STI."
                    } else {
                        "Nenhum chamado corresponde aos filtros selecionados."
                    },
                    actionLabel = if (RbacPolicy.canCreateTicket(profile)) "Abrir Novo Chamado" else null,
                    onAction = if (RbacPolicy.canCreateTicket(profile)) onOpenCreateWizard else null
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { ticket ->
                        TicketListCard(
                            ticket = ticket,
                            isStandardUser = isStandardUser,
                            onClick = { onSelectTicket(ticket.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketListCard(
    ticket: Ticket,
    isStandardUser: Boolean,
    onClick: () -> Unit
) {
    val isCommandPriority = !isStandardUser && ticket.requesterRank.isCommandPriority && !ticket.status.isClosedOrDone
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("ticket_card_${ticket.protocol}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCommandPriority) BrassGold.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isCommandPriority) 1.5.dp else 1.dp,
            color = if (isCommandPriority) BrassGold.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ticket.protocol,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (!isStandardUser) {
                        StatusPill(
                            text = if (ticket.requesterRank.isCommandPriority) "PRIORIDADE ${ticket.requesterRank.priorityBadgeLabel}" else ticket.requesterRank.code,
                            color = if (ticket.requesterRank.isCommandPriority) BrassGold else TechnicalCyan
                        )
                    }
                }
                StatusPill(text = ticket.status.label, color = ticketStatusColor(ticket.status))
            }
            Text(
                text = ticket.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = ticket.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isStandardUser) {
                            "${ticket.category.label} · ${ticket.location}"
                        } else {
                            "Solicitante: ${ticket.requesterName} • ${ticket.sector}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Aberto: ${ticket.openedAt.take(10)} · Atualizado: ${ticket.updatedAt.take(10)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Técnico: ${ticket.assignedTechnicianName ?: "Aguardando atribuição"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(text = ticket.priority.label, color = ticketPriorityColor(ticket.priority))
            }
        }
    }
}
