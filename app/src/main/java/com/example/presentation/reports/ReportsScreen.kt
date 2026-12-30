package com.example.presentation.reports

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.designsystem.SectionHeader
import com.example.core.designsystem.StatusPill
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketStatus
import com.example.domain.policy.RbacPolicy
import com.example.presentation.HelpDeskUiState
import com.example.presentation.dashboard.DistributionChartCard
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusInProgress
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    uiState: HelpDeskUiState,
    onExportCsv: (List<Ticket>, (Uri) -> Unit) -> Unit,
    onExportPdf: (List<Ticket>, (Uri) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val profile = uiState.currentProfile
    if (!RbacPolicy.canViewReports(profile)) {
        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            topBar = {
                TopAppBar(
                    title = { Text("Relatórios") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    }
                )
            }
        ) { p ->
            EmptyStatePanel(
                title = "Permissão insuficiente",
                subtitle = "Relatórios gerenciais são restritos aos perfis Técnico, Consulta, Administrador e Superadmin.",
                modifier = Modifier.padding(p)
            )
        }
        return
    }

    var categoryFilter by remember { mutableStateOf<TicketCategory?>(null) }
    var statusFilter by remember { mutableStateOf<TicketStatus?>(null) }

    val filteredTickets = remember(uiState.tickets, categoryFilter, statusFilter) {
        uiState.tickets.filter { t ->
            (categoryFilter == null || t.category == categoryFilter) &&
                (statusFilter == null || t.status == statusFilter)
        }
    }

    val byCategory = remember(filteredTickets) { filteredTickets.groupingBy { it.category.label }.eachCount() }
    val byPriority = remember(filteredTickets) { filteredTickets.groupingBy { it.priority.label }.eachCount() }
    val byStatus = remember(filteredTickets) { filteredTickets.groupingBy { it.status.label }.eachCount() }
    val byTech = remember(filteredTickets) {
        filteredTickets.map { it.assignedTechnicianName ?: "Não atribuído" }.groupingBy { it }.eachCount()
    }

    fun shareFile(uri: Uri, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = { Text("Relatórios Gerenciais STI") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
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
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Exportar Relatório Filtrado",
                            accentColor = BrassGold,
                            trailingContent = {
                                StatusPill(
                                    text = "${filteredTickets.size} chamados",
                                    color = TechnicalCyan,
                                    monospace = true
                                )
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onExportPdf(filteredTickets) { uri ->
                                        shareFile(uri, "application/pdf", "Compartilhar Relatório PDF")
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("export_pdf_button")
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Exportar PDF", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    onExportCsv(filteredTickets) { uri ->
                                        shareFile(uri, "text/csv", "Compartilhar Planilha CSV")
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("export_csv_button")
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Exportar CSV", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Filtrar por Categoria", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = categoryFilter == null, onClick = { categoryFilter = null }, label = { Text("Todas") })
                        TicketCategory.entries.forEach { c ->
                            FilterChip(
                                selected = categoryFilter == c,
                                onClick = { categoryFilter = if (categoryFilter == c) null else c },
                                label = { Text(c.label) }
                            )
                        }
                    }
                    Text("Filtrar por Status", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = statusFilter == null, onClick = { statusFilter = null }, label = { Text("Todos") })
                        TicketStatus.entries.forEach { s ->
                            FilterChip(
                                selected = statusFilter == s,
                                onClick = { statusFilter = if (statusFilter == s) null else s },
                                label = { Text(s.label) }
                            )
                        }
                    }
                }
            }

            item { DistributionChartCard("Chamados por Categoria", byCategory, TechnicalCyan) }
            item { DistributionChartCard("Chamados por Prioridade", byPriority, BrassGold) }
            item { DistributionChartCard("Chamados por Status", byStatus, StatusResolved) }
            item { DistributionChartCard("Produtividade por Técnico", byTech, StatusInProgress) }
        }
    }
}
