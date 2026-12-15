package com.example.presentation.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.InlineErrorBanner
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.SupabaseNotConfiguredCard
import com.example.core.network.SupabaseConfig
import com.example.domain.model.DeviceMetadata
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.RegistrationValidators
import com.example.domain.model.SectorOption
import com.example.ui.theme.BrassGold
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

private enum class RegistrationStage {
    FORM,
    REVIEW,
    SUBMITTED_SUCCESS
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RegistrationScreen(
    deviceMetadata: DeviceMetadata?,
    sectors: List<SectorOption>,
    rankCatalog: List<RankCatalogItem>,
    isLoading: Boolean,
    errorMessage: String?,
    onSubmitRegistration: (
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String,
        email: String,
        password: String,
        sector: String,
        termsAccepted: Boolean,
        onSubmittedWithoutSession: () -> Unit
    ) -> Unit,
    onClearMessages: () -> Unit,
    onBack: () -> Unit
) {
    var stage by remember { mutableStateOf(RegistrationStage.FORM) }
    var selectedBond by remember { mutableStateOf(EmploymentBond.MILITAR) }
    var selectedRank by remember { mutableStateOf<MilitaryRank?>(null) }
    var warName by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var selectedSector by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }

    var showRankSheet by remember { mutableStateOf(false) }
    var showSectorSheet by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }

    val effectiveRank = if (selectedBond.requiresMilitaryRank) {
        selectedRank ?: MilitaryRank.SD_EV
    } else {
        MilitaryRank.defaultForBond(selectedBond)
    }

    val emailValid = RegistrationValidators.isValidEmail(email)
    val passwordStrength = RegistrationValidators.evaluatePasswordStrength(password)
    val passwordsMatch = password.length >= 8 && password == confirmPassword
    val militaryIdentityValid = !selectedBond.requiresMilitaryRank ||
        (selectedRank != null && warName.trim().length >= 2)
    val formValid = militaryIdentityValid &&
        fullName.trim().length >= 3 &&
        emailValid &&
        selectedSector.isNotBlank() &&
        passwordsMatch &&
        termsAccepted

    val primaryIdentityPreview = remember(selectedBond, selectedRank, warName, fullName) {
        when {
            selectedBond.requiresMilitaryRank && selectedRank != null && warName.trim().isNotBlank() ->
                RegistrationValidators.formatPrimaryIdentity(selectedBond, selectedRank!!, warName, fullName)
            !selectedBond.requiresMilitaryRank && (warName.isNotBlank() || fullName.isNotBlank()) ->
                RegistrationValidators.formatPrimaryIdentity(selectedBond, effectiveRank, warName, fullName)
            else -> ""
        }
    }

    fun handleBack() {
        onClearMessages()
        when (stage) {
            RegistrationStage.SUBMITTED_SUCCESS -> onBack()
            RegistrationStage.REVIEW -> stage = RegistrationStage.FORM
            RegistrationStage.FORM -> onBack()
        }
    }

    BackHandler(onBack = ::handleBack)

    if (stage == RegistrationStage.SUBMITTED_SUCCESS) {
        RegistrationSuccessView(
            displayName = primaryIdentityPreview.ifBlank { fullName.trim() },
            fullName = fullName.trim(),
            email = email.trim().lowercase(),
            sector = selectedSector,
            bondLabel = selectedBond.label,
            onReturnToLogin = onBack
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (stage == RegistrationStage.REVIEW) "Revisar cadastro" else "Criar minha conta",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "HELP DESK — 4º DSup",
                            style = MaterialTheme.typography.labelSmall,
                            color = TechnicalCyan
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!SupabaseConfig.isConfigured) {
                    SupabaseNotConfiguredCard()
                }

                if (!errorMessage.isNullOrBlank()) {
                    InlineErrorBanner(message = errorMessage)
                }

                if (stage == RegistrationStage.REVIEW) {
                    RegistrationReviewSection(
                        bond = selectedBond,
                        rank = effectiveRank,
                        warName = warName.trim(),
                        displayName = primaryIdentityPreview.ifBlank { fullName.trim() },
                        fullName = fullName.trim(),
                        email = email.trim().lowercase(),
                        sector = selectedSector,
                        deviceMetadata = deviceMetadata,
                        isLoading = isLoading,
                        onEdit = {
                            onClearMessages()
                            stage = RegistrationStage.FORM
                        },
                        onConfirm = {
                            onSubmitRegistration(
                                selectedBond,
                                effectiveRank,
                                warName.trim(),
                                fullName.trim(),
                                email.trim().lowercase(),
                                password,
                                selectedSector,
                                termsAccepted
                            ) {
                                stage = RegistrationStage.SUBMITTED_SUCCESS
                            }
                        }
                    )
                } else {
                    // BLOCO 1 — IDENTIFICAÇÃO FUNCIONAL (DESTAQUE)
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.5.dp,
                            if (selectedRank?.isCommandPriority == true && selectedBond.requiresMilitaryRank) {
                                BrassGold.copy(alpha = 0.7f)
                            } else {
                                TechnicalCyan.copy(alpha = 0.45f)
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MilitaryTech,
                                    contentDescription = null,
                                    tint = if (selectedRank?.isCommandPriority == true && selectedBond.requiresMilitaryRank) BrassGold else TechnicalCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column {
                                    Text(
                                        text = "Identificação funcional",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Selecione seu vínculo, posto ou graduação e informe seu nome de guerra.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Vínculo *",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    EmploymentBond.entries.forEach { bond ->
                                        val isSelected = selectedBond == bond
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                selectedBond = bond
                                                onClearMessages()
                                            },
                                            label = {
                                                Text(
                                                    text = bond.label,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = TechnicalCyan.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.testTag("bond_chip_${bond.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(visible = selectedBond.requiresMilitaryRank) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    // Campo Posto / Graduação -> abre Bottom Sheet pesquisável
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Posto / Graduação *",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (selectedRank?.isCommandPriority == true) BrassGold
                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { showRankSheet = true }
                                                .testTag("register_rank_selector")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = if (selectedRank?.isCommandPriority == true) Icons.Filled.Star else Icons.Filled.MilitaryTech,
                                                        contentDescription = null,
                                                        tint = if (selectedRank?.isCommandPriority == true) BrassGold else MaterialTheme.colorScheme.primary
                                                    )
                                                    Column {
                                                        Text(
                                                            text = selectedRank?.let { "${it.fullName} (${it.shortTitle})" } ?: "Selecionar",
                                                            style = MaterialTheme.typography.bodyLarge,
                                                            fontWeight = if (selectedRank != null) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (selectedRank != null) MaterialTheme.colorScheme.onSurface
                                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        if (selectedRank?.isCommandPriority == true) {
                                                            Text(
                                                                text = "Prioridade máxima automática na fila STI",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = BrassGold
                                                            )
                                                        }
                                                    }
                                                }
                                                Icon(
                                                    imageVector = Icons.Filled.ChevronRight,
                                                    contentDescription = "Abrir lista de postos e graduações",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    // Campo Nome de guerra em destaque
                                    OutlinedTextField(
                                        value = warName,
                                        onValueChange = {
                                            warName = it
                                            onClearMessages()
                                        },
                                        label = { Text("Nome de guerra *") },
                                        placeholder = { Text("Ex.: Azevedo") },
                                        leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                        singleLine = true,
                                        supportingText = {
                                            Text("Aparecerá como sua identificação principal no sistema.")
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("register_war_name_input")
                                    )
                                }
                            }

                            AnimatedVisibility(visible = !selectedBond.requiresMilitaryRank) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = TechnicalCyan.copy(alpha = 0.1f),
                                        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.3f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${selectedBond.label}: não é necessário selecionar patente militar.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TechnicalCyan,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = warName,
                                        onValueChange = {
                                            warName = it
                                            onClearMessages()
                                        },
                                        label = { Text("Nome de exibição / Apelido (opcional)") },
                                        placeholder = { Text("Ex.: Ana Paula") },
                                        leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("register_war_name_input")
                                    )
                                }
                            }

                            if (primaryIdentityPreview.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Identificação principal no sistema",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = primaryIdentityPreview,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        StatusPill(
                                            text = if (selectedBond.requiresMilitaryRank && selectedRank?.isCommandPriority == true) {
                                                "★ ${selectedRank!!.priorityBadgeLabel}"
                                            } else {
                                                selectedBond.label
                                            },
                                            color = if (selectedBond.requiresMilitaryRank && selectedRank?.isCommandPriority == true) {
                                                BrassGold
                                            } else {
                                                TechnicalCyan
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // BLOCO 2 — DADOS PESSOAIS
                    SectionCard(title = "Dados pessoais") {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = {
                                fullName = it
                                onClearMessages()
                            },
                            label = { Text("Nome completo *") },
                            placeholder = { Text("Digite seu nome completo") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            singleLine = true,
                            isError = fullName.isNotEmpty() && fullName.trim().length < 3,
                            supportingText = {
                                if (fullName.isNotEmpty() && fullName.trim().length < 3) {
                                    Text("Informe seu nome completo.")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_name_input")
                        )

                        OutlinedTextField(
                            value = email,
                            onValueChange = {
                                email = it
                                onClearMessages()
                            },
                            label = { Text("E-mail *") },
                            placeholder = { Text("seuemail@exemplo.com") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            isError = email.isNotEmpty() && !emailValid,
                            supportingText = {
                                if (email.isNotEmpty() && !emailValid) {
                                    Text("Informe um e-mail válido (ex.: nome@exemplo.com).")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_email_input")
                        )
                    }

                    // BLOCO 3 — VÍNCULO E SETOR
                    SectionCard(title = "Vínculo e setor") {
                        Text(
                            text = "Setor *",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showSectorSheet = true }
                                .testTag("register_sector_selector")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Badge,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = selectedSector.ifBlank { "Selecionar setor" },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (selectedSector.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                                        color = if (selectedSector.isNotBlank()) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Abrir lista de setores",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // BLOCO 4 — SEGURANÇA DA CONTA
                    SectionCard(title = "Segurança da conta") {
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                onClearMessages()
                            },
                            label = { Text("Senha *") },
                            placeholder = { Text("••••••••••••") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showPassword) "Ocultar senha" else "Mostrar senha"
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_password_input")
                        )

                        PasswordStrengthIndicator(strength = passwordStrength)

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                onClearMessages()
                            },
                            label = { Text("Confirmar senha *") },
                            placeholder = { Text("••••••••••••") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                    Icon(
                                        imageVector = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showConfirmPassword) "Ocultar confirmação" else "Mostrar confirmação"
                                    )
                                }
                            },
                            visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            isError = confirmPassword.isNotEmpty() && !passwordsMatch,
                            supportingText = {
                                if (confirmPassword.isNotEmpty() && password != confirmPassword) {
                                    Text("As senhas não conferem.")
                                } else if (password.isNotEmpty() && password.length < 8) {
                                    Text("Use pelo menos 8 caracteres.")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_confirm_password_input")
                        )
                    }

                    // BLOCO 5 — IDENTIFICAÇÃO DO DISPOSITIVO E CONSENTIMENTO
                    SectionCard(title = "Identificação do dispositivo") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Devices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "O aplicativo registrará informações técnicas básicas do celular para identificação e segurança.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Você poderá revisar essas informações antes do envio.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { termsAccepted = !termsAccepted }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = termsAccepted,
                                onCheckedChange = { termsAccepted = it },
                                modifier = Modifier.testTag("register_terms_checkbox")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Aceito os termos de uso e a política de privacidade.",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { showTermsDialog = true },
                                    modifier = Modifier.padding(0.dp)
                                ) {
                                    Text("Ler termos e política de privacidade", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    // CTA PRINCIPAL
                    Button(
                        onClick = {
                            onClearMessages()
                            stage = RegistrationStage.REVIEW
                        },
                        enabled = formValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("register_review_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "CRIAR CONTA",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Seu cadastro ficará aguardando aprovação da administração.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }
            }
        }
    }

    if (showRankSheet) {
        RankPickerBottomSheet(
            ranks = rankCatalog,
            selectedRank = selectedRank,
            onSelect = {
                selectedRank = it
                onClearMessages()
            },
            onDismiss = { showRankSheet = false }
        )
    }

    if (showSectorSheet) {
        SectorPickerBottomSheet(
            sectors = sectors,
            selectedSector = selectedSector,
            onSelect = {
                selectedSector = it
                onClearMessages()
            },
            onDismiss = { showSectorSheet = false }
        )
    }

    if (showTermsDialog) {
        TermsAndPrivacyDialog(onDismiss = { showTermsDialog = false })
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun RegistrationReviewSection(
    bond: EmploymentBond,
    rank: MilitaryRank,
    warName: String,
    displayName: String,
    fullName: String,
    email: String,
    sector: String,
    deviceMetadata: DeviceMetadata?,
    isLoading: Boolean,
    onEdit: () -> Unit,
    onConfirm: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = TechnicalCyan)
                Text(
                    text = "Revisão antes do envio",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Identificação principal no sistema",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            ReviewRow("Vínculo", bond.label)
            if (bond.requiresMilitaryRank) {
                ReviewRow(
                    label = "Posto / Graduação",
                    value = buildString {
                        append("${rank.fullName} (${rank.shortTitle})")
                        if (rank.isCommandPriority) append(" • Prioridade máxima")
                    }
                )
                ReviewRow("Nome de guerra", warName)
            } else if (warName.isNotBlank()) {
                ReviewRow("Nome de exibição", warName)
            }
            ReviewRow("Nome completo", fullName)
            ReviewRow("E-mail", email)
            ReviewRow("Setor", sector)
            ReviewRow("Termos e privacidade", "Aceitos pelo usuário")
            ReviewRow("Status inicial", "Aguardando aprovação da administração")
        }
    }

    DeviceTransparencyCard(deviceMetadata = deviceMetadata)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(
            onClick = onEdit,
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Editar")
        }
        Button(
            onClick = onConfirm,
            enabled = !isLoading && SupabaseConfig.isConfigured,
            modifier = Modifier
                .weight(1.4f)
                .height(52.dp)
                .testTag("register_confirm_submit_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Confirmar envio", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RegistrationSuccessView(
    displayName: String,
    fullName: String,
    email: String,
    sector: String,
    bondLabel: String,
    onReturnToLogin: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, StatusResolved.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Cadastro enviado com sucesso",
                    tint = StatusResolved,
                    modifier = Modifier.size(64.dp)
                )
                StatusPill(
                    text = "Aguardando aprovação",
                    color = StatusWaiting
                )
                Text(
                    text = "Cadastro enviado com sucesso!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Sua solicitação está aguardando aprovação da administração do HELP DESK — 4º DSup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(fullName, style = MaterialTheme.typography.bodySmall)
                        Text("$bondLabel • $sector", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = onReturnToLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("register_success_back_login_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Voltar para o Login")
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}
