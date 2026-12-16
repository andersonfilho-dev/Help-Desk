package com.example.presentation.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.InstitutionalSector
import com.example.domain.model.SectorOption
import com.example.domain.model.UserProfile
import com.example.ui.theme.BrassGold
import com.example.ui.theme.TechnicalCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileSheet(
    profile: UserProfile,
    sectors: List<SectorOption>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (fullName: String, warName: String, sector: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fullName by remember(profile.id) { mutableStateOf(profile.fullName) }
    var warName by remember(profile.id) { mutableStateOf(profile.warName) }
    var selectedSector by remember(profile.id) { mutableStateOf(profile.sector) }
    var sectorPickerExpanded by remember { mutableStateOf(false) }
    var sectorQuery by remember { mutableStateOf("") }

    val availableSectors = remember(sectors, profile.sector) {
        val active = sectors.filter { it.isActive }.map { it.name }
        val base = if (active.isNotEmpty()) active else InstitutionalSector.entries.map { it.label }
        if (profile.sector.isNotBlank() && base.none { it.equals(profile.sector, ignoreCase = true) }) {
            listOf(profile.sector) + base
        } else {
            base
        }
    }

    val filteredSectors = remember(availableSectors, sectorQuery) {
        val q = sectorQuery.trim()
        if (q.isBlank()) availableSectors
        else availableSectors.filter { it.contains(q, ignoreCase = true) }
    }

    val previewDisplayName = remember(profile.bond, profile.rank, warName, fullName) {
        val trimmedWar = warName.trim()
        val trimmedFull = fullName.trim().ifBlank { profile.fullName }
        when {
            profile.bond.requiresMilitaryRank && trimmedWar.isNotEmpty() ->
                "${profile.rank.shortTitle} $trimmedWar"
            profile.bond.requiresMilitaryRank ->
                "${profile.rank.shortTitle} $trimmedFull"
            trimmedWar.isNotEmpty() ->
                trimmedWar
            else ->
                trimmedFull
        }
    }

    val nameValid = fullName.trim().length >= 3
    val warValid = !profile.bond.requiresMilitaryRank || warName.trim().length >= 2
    val sectorValid = selectedSector.trim().length >= 2
    val hasChanges = fullName.trim() != profile.fullName.trim() ||
        warName.trim() != profile.warName.trim() ||
        selectedSector.trim() != profile.sector.trim()

    val canSave = !isSaving && nameValid && warValid && sectorValid && hasChanges

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Editar Informações do Perfil",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // Live functional identity preview
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TechnicalCyan.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Badge,
                        contentDescription = null,
                        tint = if (profile.rank.isCommandPriority) BrassGold else TechnicalCyan,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "Como você aparece no sistema",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = previewDisplayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Nome de Guerra / Nome de exibição
            OutlinedTextField(
                value = warName,
                onValueChange = { warName = it.take(40) },
                label = {
                    Text(
                        if (profile.bond.requiresMilitaryRank) "Nome de guerra *"
                        else "Nome de exibição (opcional)"
                    )
                },
                placeholder = {
                    Text(
                        if (profile.bond.requiresMilitaryRank) "Ex.: Azevedo"
                        else "Como prefere ser identificado"
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                isError = profile.bond.requiresMilitaryRank && warName.isNotEmpty() && !warValid,
                supportingText = {
                    if (profile.bond.requiresMilitaryRank && !warValid) {
                        Text("Informe ao menos 2 caracteres para seu nome de guerra.")
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_war_name_input")
            )

            // Nome completo
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it.take(120) },
                label = { Text("Nome completo *") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                isError = fullName.isNotEmpty() && !nameValid,
                supportingText = {
                    if (!nameValid) {
                        Text("Informe seu nome completo (mínimo 3 caracteres).")
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_full_name_input")
            )

            // Seletor de Setor
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Setor / Seção *",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sectorPickerExpanded = !sectorPickerExpanded }
                        .testTag("edit_profile_sector_selector")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Business, contentDescription = null, tint = TechnicalCyan)
                            Text(
                                text = selectedSector.ifBlank { "Selecionar setor" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Alternar lista de setores")
                    }
                }

                if (sectorPickerExpanded) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = sectorQuery,
                                onValueChange = { sectorQuery = it },
                                placeholder = { Text("Filtrar setores...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 210.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                filteredSectors.forEachIndexed { idx, item ->
                                    val selected = item.equals(selectedSector, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedSector = item
                                                sectorPickerExpanded = false
                                                sectorQuery = ""
                                            }
                                            .padding(horizontal = 10.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) TechnicalCyan else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selecionado",
                                                tint = TechnicalCyan,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (idx < filteredSectors.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Campos gerenciados pela STI (somente leitura)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Posto/Graduação (${profile.rank.fullName}), vínculo (${profile.bond.label}), e-mail e perfil de acesso são validados pela Administração STI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("edit_profile_cancel_button")
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = { onSave(fullName.trim(), warName.trim(), selectedSector.trim()) },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("edit_profile_save_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Salvar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
