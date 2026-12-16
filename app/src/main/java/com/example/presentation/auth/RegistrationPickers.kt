package com.example.presentation.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.StatusPill
import com.example.domain.model.MilitaryRank
import com.example.domain.model.PasswordStrength
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.SectorOption
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankPickerBottomSheet(
    ranks: List<RankCatalogItem>,
    selectedRank: MilitaryRank?,
    onSelect: (MilitaryRank) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val militaryItems = remember(ranks, query) {
        val activeMilitary = ranks
            .filter { it.isActive && it.toMilitaryRank().isMilitary }
            .ifEmpty {
                MilitaryRank.militaryEntries.map {
                    RankCatalogItem(it.code, it.fullName, it.shortTitle, it.group, it.level, it.isCommandPriority, true)
                }
            }
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            activeMilitary
        } else {
            activeMilitary.filter { item ->
                item.label.contains(cleanQuery, ignoreCase = true) ||
                    item.code.contains(cleanQuery, ignoreCase = true) ||
                    item.shortTitle.contains(cleanQuery, ignoreCase = true) ||
                    item.category.contains(cleanQuery, ignoreCase = true)
            }
        }
    }

    val grouped = remember(militaryItems) {
        val orderedCategories = listOf("Oficiais", "Praças")
        val byCat = militaryItems.groupBy { item ->
            when {
                item.category.contains("Oficial", ignoreCase = true) || item.category.contains("Comando", ignoreCase = true) -> "Oficiais"
                item.category.contains("Praça", ignoreCase = true) || item.category.contains("Sargento", ignoreCase = true) || item.category.contains("Cabo", ignoreCase = true) -> "Praças"
                else -> item.toMilitaryRank().group
            }
        }
        orderedCategories.mapNotNull { cat -> byCat[cat]?.let { cat to it } } +
            byCat.entries.filter { it.key !in orderedCategories }.map { it.key to it.value }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "Selecionar posto ou graduação",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "01 (TC) e 02 (Maj) possuem prioridade máxima automática na fila STI.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Pesquisar posto ou graduação...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpar pesquisa")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rank_sheet_search_input")
            )

            Spacer(Modifier.height(10.dp))

            if (grouped.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Nenhum posto ou graduação encontrado para \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    grouped.forEach { (categoryName, itemsInGroup) ->
                        item(key = "header_$categoryName") {
                            Text(
                                text = categoryName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }
                        items(itemsInGroup, key = { it.code }) { item ->
                            val rank = item.toMilitaryRank()
                            val isSelected = selectedRank == rank
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    item.isCommandPriority -> BrassGold.copy(alpha = 0.08f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        item.isCommandPriority -> BrassGold.copy(alpha = 0.45f)
                                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onSelect(rank)
                                        onDismiss()
                                    }
                                    .testTag("rank_option_${rank.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (item.isCommandPriority) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = BrassGold,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = if (isSelected || item.isCommandPriority) FontWeight.Bold else FontWeight.Medium
                                            )
                                            if (item.isCommandPriority) {
                                                Text(
                                                    text = if (rank == MilitaryRank.TC) "01 — Prioridade máxima na fila" else "02 — Prioridade máxima na fila",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = BrassGold
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StatusPill(
                                            text = if (item.isCommandPriority) rank.priorityBadgeLabel else item.shortTitle,
                                            color = if (item.isCommandPriority) BrassGold else TechnicalCyan
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Selecionado",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectorPickerBottomSheet(
    sectors: List<SectorOption>,
    selectedSector: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val filteredSectors = remember(sectors, query) {
        val active = sectors.filter { it.isActive }
        val clean = query.trim()
        if (clean.isBlank()) active else active.filter { it.name.contains(clean, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "Selecionar setor",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Setores cadastrados pela administração do 4º DSup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Pesquisar setor ou seção...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpar pesquisa")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sector_sheet_search_input")
            )

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredSectors, key = { it.id }) { sector ->
                    val isSelected = selectedSector.equals(sector.name, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(sector.name)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sector.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Selecionado",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordStrengthIndicator(strength: PasswordStrength) {
    if (strength == PasswordStrength.EMPTY) return
    val activeColor = when (strength) {
        PasswordStrength.WEAK -> StatusCritical
        PasswordStrength.FAIR -> StatusWaiting
        PasswordStrength.GOOD -> TechnicalCyan
        PasswordStrength.STRONG -> StatusResolved
        PasswordStrength.EMPTY -> MaterialTheme.colorScheme.outline
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (segment in 1..4) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (segment <= strength.score) activeColor
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Força da senha: ${strength.label}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = activeColor
            )
            Text(
                text = "Use 8+ caracteres, maiúsculas, números e símbolos",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TermsAndPrivacyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Termos de Uso e Privacidade") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "HELP DESK — 4º DSup",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "1. Aprovação institucional: todo cadastro permanece com status PENDENTE até validação de um administrador da Seção de Tecnologia da Informação (STI).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "2. Identificação funcional: seu posto/graduação, vínculo, nome de guerra e setor são utilizados exclusivamente para identificação interna e ordenação da fila de chamados.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Text(
                    text = "3. Identificação técnica do dispositivo: registramos apenas fabricante, modelo, versão do Android, versão do app e um UUID único gerado para esta instalação, para fins de segurança e auditoria.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "4. Garantia de privacidade: o aplicativo NÃO coleta IMEI, IMSI, endereço MAC, lista de contatos, localização ou arquivos pessoais.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusResolved,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Entendi")
            }
        }
    )
}
