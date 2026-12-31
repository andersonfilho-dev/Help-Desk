package com.example.presentation.tickets

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.ticketPriorityColor
import com.example.core.qr.AssetQrCodec
import com.example.domain.model.Asset
import com.example.domain.model.AssetType
import com.example.domain.model.Ticket
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketPriority
import com.example.presentation.HelpDeskUiState
import com.example.presentation.inventory.MachineXRayCard
import com.example.presentation.inventory.QrScannerDialog
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PendingAttachment(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

object TicketWizardValidator {
    const val MAX_ATTACHMENT_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_ATTACHMENTS_COUNT: Int = 5
    val ALLOWED_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "application/pdf"
    )

    fun validateDescription(title: String, description: String): String? = when {
        title.trim().length < 4 -> "Informe um título objetivo com pelo menos 4 caracteres."
        description.trim().length < 8 -> "Descreva o problema com pelo menos 8 caracteres para agilizar o atendimento."
        else -> null
    }

    fun buildLocationValue(
        sector: String,
        roomOrArea: String,
        useCustomLocation: Boolean,
        customLocation: String
    ): String {
        if (useCustomLocation) return customLocation.trim()
        val cleanSector = sector.trim()
        val cleanRoom = roomOrArea.trim()
        return when {
            cleanSector.isBlank() -> ""
            cleanRoom.isBlank() -> ""
            else -> "$cleanSector — $cleanRoom"
        }
    }

    fun validateLocation(
        sector: String,
        roomOrArea: String,
        useCustomLocation: Boolean,
        customLocation: String
    ): String? {
        if (sector.trim().isBlank()) return "Selecione o setor solicitante."
        if (useCustomLocation) {
            if (customLocation.trim().length < 3) {
                return "Informe a localização autorizada com pelo menos 3 caracteres."
            }
        } else {
            if (roomOrArea.trim().length < 2) {
                return "Informe a sala, seção ou ambiente onde o atendimento será realizado."
            }
        }
        return null
    }

    fun validateAttachment(mimeType: String, sizeBytes: Long, currentCount: Int): String? = when {
        currentCount >= MAX_ATTACHMENTS_COUNT ->
            "Você pode anexar no máximo $MAX_ATTACHMENTS_COUNT arquivos por chamado."
        mimeType.lowercase() !in ALLOWED_MIME_TYPES ->
            "Formato não suportado ($mimeType). Use imagens JPG, PNG, WEBP ou documentos PDF."
        sizeBytes <= 0L ->
            "Arquivo vazio ou inacessível."
        sizeBytes > MAX_ATTACHMENT_BYTES ->
            "Arquivo excede o limite de 10 MB."
        else -> null
    }

    fun generateClientProtocol(): String {
        val yearStr = SimpleDateFormat("yyyy", Locale.US).format(Date())
        val suffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
        return "STI-$yearStr-$suffix"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTicketWizardScreen(
    uiState: HelpDeskUiState,
    initialAsset: Asset? = uiState.pendingTicketAsset,
    initialSearchQuery: String? = uiState.pendingTicketSearchQuery,
    onClearPrefill: () -> Unit = {},
    onSubmitTicket: (
        title: String,
        description: String,
        category: TicketCategory,
        priority: TicketPriority,
        sector: String,
        location: String,
        asset: Asset?,
        attachments: List<Uri>,
        clientProtocol: String,
        onSuccess: (Ticket) -> Unit
    ) -> Unit,
    onOpenCreatedTicket: (String) -> Unit,
    onClose: () -> Unit
) {
    val profile = uiState.currentProfile ?: return
    val context = LocalContext.current

    val activeSectors = remember(uiState.sectors) {
        uiState.sectors.filter { it.isActive }.map { it.name }
    }
    val initialSector = remember(profile.sector, activeSectors, initialAsset) {
        val assetSector = initialAsset?.sector?.trim().orEmpty()
        when {
            assetSector.isNotBlank() ->
                activeSectors.firstOrNull { it.equals(assetSector, ignoreCase = true) } ?: assetSector
            profile.sector.isNotBlank() && !profile.sector.equals("Não informado", ignoreCase = true) -> profile.sector
            activeSectors.isNotEmpty() -> activeSectors.first()
            else -> ""
        }
    }

    var currentStep by remember { mutableIntStateOf(1) }
    var selectedCategory by remember(initialAsset?.id) {
        mutableStateOf(initialAsset?.let { suggestCategoryForAsset(it.type) })
    }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(TicketPriority.MEDIA) }
    var selectedSector by remember(initialSector) { mutableStateOf(initialSector) }
    var roomOrArea by remember(initialAsset?.id) {
        mutableStateOf(initialAsset?.location?.trim().orEmpty())
    }
    var useCustomLocation by remember { mutableStateOf(false) }
    var customLocation by remember { mutableStateOf("") }
    var selectedAsset by remember(initialAsset?.id) { mutableStateOf(initialAsset) }
    var assetSearch by remember(initialSearchQuery) { mutableStateOf(initialSearchQuery.orEmpty()) }
    var showStep1QrScanner by remember { mutableStateOf(false) }
    val pendingAttachments = remember { mutableStateListOf<PendingAttachment>() }
    var attachmentError by remember { mutableStateOf<String?>(null) }
    var stepValidationError by remember { mutableStateOf<String?>(null) }
    var createdTicket by remember { mutableStateOf<Ticket?>(null) }
    val clientProtocol = remember { TicketWizardValidator.generateClientProtocol() }

    val totalSteps = 6
    val stepTitles = listOf(
        "Categoria do problema",
        "Descrição do chamado",
        "Localização do atendimento",
        "Equipamento relacionado",
        "Anexos (opcional)",
        "Revisão e envio"
    )

    fun applyScannedAsset(asset: Asset) {
        selectedAsset = asset
        if (selectedCategory == null) {
            selectedCategory = suggestCategoryForAsset(asset.type)
        }
        if (asset.sector.isNotBlank()) {
            selectedSector = activeSectors.firstOrNull {
                it.equals(asset.sector.trim(), ignoreCase = true)
            } ?: asset.sector.trim()
        }
        if (asset.location.isNotBlank()) {
            roomOrArea = asset.location.trim()
        }
        assetSearch = ""
        stepValidationError = null
    }

    fun handlePickUri(uri: Uri) {
        attachmentError = null
        val info = inspectAttachmentUri(context, uri)
        if (info == null) {
            attachmentError = "Não foi possível ler os dados do arquivo selecionado."
            return
        }
        val err = TicketWizardValidator.validateAttachment(
            mimeType = info.mimeType,
            sizeBytes = info.sizeBytes,
            currentCount = pendingAttachments.size
        )
        if (err != null) {
            attachmentError = err
        } else if (pendingAttachments.none { it.uri == uri }) {
            pendingAttachments.add(info)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) handlePickUri(uri)
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) handlePickUri(uri)
    }

    BackHandler {
        if (createdTicket != null) {
            onClearPrefill()
            onClose()
        } else if (currentStep > 1) {
            stepValidationError = null
            currentStep--
        } else {
            onClearPrefill()
            onClose()
        }
    }

    if (createdTicket != null) {
        val ticket = createdTicket!!
        TicketCreatedConfirmationView(
            ticket = ticket,
            onViewTicket = {
                onClearPrefill()
                onOpenCreatedTicket(ticket.id)
            },
            onDone = {
                onClearPrefill()
                onClose()
            }
        )
        return
    }

    val computedLocation = TicketWizardValidator.buildLocationValue(
        sector = selectedSector,
        roomOrArea = roomOrArea,
        useCustomLocation = useCustomLocation,
        customLocation = customLocation
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Abrir Novo Chamado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Etapa $currentStep de $totalSteps · ${stepTitles[currentStep - 1]}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (currentStep > 1) {
                                stepValidationError = null
                                currentStep--
                            } else {
                                onClearPrefill()
                                onClose()
                            }
                        },
                        modifier = Modifier.testTag("wizard_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentStep > 1) {
                        OutlinedButton(
                            onClick = {
                                stepValidationError = null
                                currentStep--
                            },
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("wizard_prev_button")
                        ) {
                            Text("Voltar")
                        }
                    }

                    if (currentStep < totalSteps) {
                        Button(
                            onClick = {
                                val error = when (currentStep) {
                                    1 -> if (selectedCategory == null) "Selecione a categoria do problema para continuar." else null
                                    2 -> TicketWizardValidator.validateDescription(title, description)
                                    3 -> TicketWizardValidator.validateLocation(
                                        sector = selectedSector,
                                        roomOrArea = roomOrArea,
                                        useCustomLocation = useCustomLocation,
                                        customLocation = customLocation
                                    )
                                    else -> null
                                }
                                if (error != null) {
                                    stepValidationError = error
                                } else {
                                    stepValidationError = null
                                    currentStep++
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("wizard_next_button")
                        ) {
                            Text(
                                text = if (currentStep == 4 || currentStep == 5) "Avançar" else "Continuar",
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Button(
                            onClick = {
                                val cat = selectedCategory ?: return@Button
                                val descErr = TicketWizardValidator.validateDescription(title, description)
                                val locErr = TicketWizardValidator.validateLocation(
                                    sector = selectedSector,
                                    roomOrArea = roomOrArea,
                                    useCustomLocation = useCustomLocation,
                                    customLocation = customLocation
                                )
                                if (descErr != null || locErr != null) {
                                    stepValidationError = descErr ?: locErr
                                    return@Button
                                }
                                stepValidationError = null
                                onSubmitTicket(
                                    title.trim(),
                                    description.trim(),
                                    cat,
                                    priority,
                                    selectedSector.trim(),
                                    computedLocation,
                                    selectedAsset,
                                    pendingAttachments.map { it.uri },
                                    clientProtocol
                                ) { created ->
                                    createdTicket = created
                                }
                            },
                            enabled = !uiState.isLoading && selectedCategory != null && computedLocation.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("wizard_submit_ticket_button")
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Enviando chamado...")
                            } else {
                                Text("CONFIRMAR E ENVIAR CHAMADO", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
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
            LinearProgressIndicator(
                progress = { currentStep.toFloat() / totalSteps.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                stepValidationError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StatusCritical.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusCritical.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = StatusCritical,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                selectedAsset?.let { asset ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StatusResolved.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, StatusResolved.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wizard_linked_asset_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Computer, contentDescription = null, tint = StatusResolved)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Máquina identificada: ${asset.identification}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        append(asset.displayPatrimony)
                                        append(" · ")
                                        append(asset.displayPlace)
                                        if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                                            append(" · IP ${asset.ipAddress}")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                when (currentStep) {
                    1 -> StepCategoryContent(
                        selectedCategory = selectedCategory,
                        onSelectCategory = {
                            selectedCategory = it
                            stepValidationError = null
                        },
                        onScanQr = { showStep1QrScanner = true }
                    )

                    2 -> StepDescriptionContent(
                        title = title,
                        onTitleChange = {
                            title = it
                            stepValidationError = null
                        },
                        description = description,
                        onDescriptionChange = {
                            description = it
                            stepValidationError = null
                        },
                        priority = priority,
                        onPriorityChange = { priority = it }
                    )

                    3 -> StepLocationContent(
                        sectors = activeSectors,
                        selectedSector = selectedSector,
                        onSectorChange = {
                            selectedSector = it
                            stepValidationError = null
                        },
                        roomOrArea = roomOrArea,
                        onRoomOrAreaChange = {
                            roomOrArea = it
                            stepValidationError = null
                        },
                        useCustomLocation = useCustomLocation,
                        onUseCustomChange = {
                            useCustomLocation = it
                            stepValidationError = null
                        },
                        customLocation = customLocation,
                        onCustomLocationChange = {
                            customLocation = it
                            stepValidationError = null
                        },
                        computedLocation = computedLocation
                    )

                    4 -> StepEquipmentContent(
                        assets = uiState.assets,
                        userSector = selectedSector.ifBlank { profile.sector },
                        userName = profile.warName.ifBlank { profile.fullName },
                        selectedAsset = selectedAsset,
                        searchQuery = assetSearch,
                        onSearchChange = { assetSearch = it },
                        onSelectAsset = { asset ->
                            if (asset != null) {
                                applyScannedAsset(asset)
                            } else {
                                selectedAsset = null
                            }
                        },
                        onQrResolved = { asset -> applyScannedAsset(asset) }
                    )

                    5 -> StepAttachmentsContent(
                        attachments = pendingAttachments,
                        errorMessage = attachmentError,
                        onPickImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickPdf = {
                            pdfPicker.launch(arrayOf("application/pdf"))
                        },
                        onRemove = { pendingAttachments.remove(it) }
                    )

                    6 -> StepReviewContent(
                        category = selectedCategory,
                        title = title,
                        description = description,
                        priority = priority,
                        sector = selectedSector,
                        location = computedLocation,
                        asset = selectedAsset,
                        attachments = pendingAttachments,
                        onJumpToStep = { step ->
                            stepValidationError = null
                            currentStep = step
                        }
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showStep1QrScanner) {
        QrScannerDialog(
            title = "Ler QR Code da Máquina",
            onCodeScanned = { raw ->
                showStep1QrScanner = false
                val parsed = AssetQrCodec.parseQrPayload(raw, uiState.assets)
                val resolved = parsed.matchedAsset ?: parsed.snapshot?.toAssetOrNull()
                if (resolved != null) {
                    applyScannedAsset(resolved)
                } else {
                    assetSearch = AssetQrCodec.extractSearchFallback(raw)
                    currentStep = 4
                }
            },
            onDismiss = { showStep1QrScanner = false }
        )
    }
}

@Composable
private fun StepCategoryContent(
    selectedCategory: TicketCategory?,
    onSelectCategory: (TicketCategory) -> Unit,
    onScanQr: () -> Unit
) {
    OutlinedButton(
        onClick = onScanQr,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, TechnicalCyan.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("wizard_step1_scan_qr_button")
    ) {
        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = TechnicalCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Ler QR Code da Máquina (preenche tudo)", fontWeight = FontWeight.Bold)
    }

    Text(
        text = "Qual o tipo de suporte necessário?",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Escolha a categoria que melhor descreve o problema.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val categories = TicketCategory.entries
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { category ->
                    val selected = selectedCategory == category
                    Card(
                        onClick = { onSelectCategory(category) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wizard_category_${category.name.lowercase()}"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            width = if (selected) 1.8.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 3.dp else 1.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconBadge(
                                icon = categoryIcon(category),
                                tint = if (selected) MaterialTheme.colorScheme.primary else TechnicalCyan,
                                containerSize = 40.dp,
                                iconSize = 22.dp,
                                shape = RoundedCornerShape(12.dp)
                            )
                            Text(
                                text = category.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StepDescriptionContent(
    title: String,
    onTitleChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    priority: TicketPriority,
    onPriorityChange: (TicketPriority) -> Unit
) {
    Text(
        text = "Descreva o problema",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Informe um título curto e os detalhes do que está acontecendo.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    OutlinedTextField(
        value = title,
        onValueChange = onTitleChange,
        label = { Text("Título objetivo *") },
        placeholder = { Text("Ex.: Impressora não imprime na rede") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wizard_title_input")
    )

    OutlinedTextField(
        value = description,
        onValueChange = onDescriptionChange,
        label = { Text("Descrição detalhada *") },
        placeholder = { Text("Explique quando o problema começou, mensagens de erro exibidas ou o que já foi tentado.") },
        minLines = 4,
        maxLines = 8,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wizard_description_input")
    )

    Text(
        text = "Urgência percebida",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TicketPriority.entries.forEach { item ->
            FilterChip(
                selected = priority == item,
                onClick = { onPriorityChange(item) },
                label = { Text(item.label, maxLines = 1) },
                modifier = Modifier.testTag("wizard_priority_${item.name.lowercase()}")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepLocationContent(
    sectors: List<String>,
    selectedSector: String,
    onSectorChange: (String) -> Unit,
    roomOrArea: String,
    onRoomOrAreaChange: (String) -> Unit,
    useCustomLocation: Boolean,
    onUseCustomChange: (Boolean) -> Unit,
    customLocation: String,
    onCustomLocationChange: (String) -> Unit,
    computedLocation: String
) {
    var sectorExpanded by remember { mutableStateOf(false) }

    Text(
        text = "Onde precisa do atendimento?",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "A localização é obrigatória para a equipe STI localizar seu posto rapidamente.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    ExposedDropdownMenuBox(
        expanded = sectorExpanded,
        onExpandedChange = { sectorExpanded = it }
    ) {
        OutlinedTextField(
            value = selectedSector,
            onValueChange = {},
            readOnly = true,
            label = { Text("Setor / Seção *") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sectorExpanded) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
                .testTag("wizard_sector_dropdown")
        )
        ExposedDropdownMenu(
            expanded = sectorExpanded,
            onDismissRequest = { sectorExpanded = false }
        ) {
            sectors.forEach { sec ->
                DropdownMenuItem(
                    text = { Text(sec) },
                    onClick = {
                        onSectorChange(sec)
                        sectorExpanded = false
                    }
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !useCustomLocation,
            onClick = { onUseCustomChange(false) },
            label = { Text("Setor + Sala/Ambiente") },
            modifier = Modifier.testTag("wizard_location_mode_structured")
        )
        FilterChip(
            selected = useCustomLocation,
            onClick = { onUseCustomChange(true) },
            label = { Text("Outra localização") },
            modifier = Modifier.testTag("wizard_location_mode_custom")
        )
    }

    if (!useCustomLocation) {
        OutlinedTextField(
            value = roomOrArea,
            onValueChange = onRoomOrAreaChange,
            label = { Text("Sala, guichê ou ambiente *") },
            placeholder = { Text("Ex.: Sala 04, Mesa 2, Recepção") },
            leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wizard_room_input")
        )
    } else {
        OutlinedTextField(
            value = customLocation,
            onValueChange = onCustomLocationChange,
            label = { Text("Localização autorizada *") },
            placeholder = { Text("Ex.: Pavilhão de Suprimentos — Depósito B") },
            leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wizard_custom_location_input")
        )
    }

    if (computedLocation.isNotBlank()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Localização que será registrada:", style = MaterialTheme.typography.labelSmall)
                    Text(computedLocation, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StepEquipmentContent(
    assets: List<Asset>,
    userSector: String,
    userName: String,
    selectedAsset: Asset?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectAsset: (Asset?) -> Unit,
    onQrResolved: (Asset) -> Unit
) {
    Text(
        text = "Equipamento relacionado (opcional)",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Vincule um equipamento do patrimônio se o chamado envolver um computador, impressora ou periférico específico.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (selectedAsset != null) {
        MachineXRayCard(asset = selectedAsset)
    }

    Card(
        onClick = { onSelectAsset(null) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selectedAsset == null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (selectedAsset == null) 1.5.dp else 1.dp,
            color = if (selectedAsset == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wizard_no_asset_option")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(selected = selectedAsset == null, onClick = { onSelectAsset(null) })
            Column(modifier = Modifier.weight(1f)) {
                Text("Não depende de equipamento / Não cadastrado", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Use esta opção para sistemas, acessos, rede ou equipamentos sem patrimônio listado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    var showQrScanner by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = { showQrScanner = true },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("wizard_scan_qr_button")
    ) {
        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Ler QR Code da Máquina")
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Vincular Equipamento via QR",
            onCodeScanned = { raw ->
                showQrScanner = false
                val parsed = AssetQrCodec.parseQrPayload(raw, assets)
                val resolved = parsed.matchedAsset ?: parsed.snapshot?.toAssetOrNull()
                if (resolved != null) {
                    onQrResolved(resolved)
                } else {
                    onSearchChange(AssetQrCodec.extractSearchFallback(raw))
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (assets.isNotEmpty()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Buscar por patrimônio, modelo, IP ou setor...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wizard_asset_search")
        )

        val sortedAssets = remember(assets, userSector, userName, searchQuery) {
            assets
                .filter { asset ->
                    searchQuery.isBlank() ||
                        asset.patrimonyCode.contains(searchQuery, ignoreCase = true) ||
                        asset.identification.contains(searchQuery, ignoreCase = true) ||
                        asset.model.contains(searchQuery, ignoreCase = true) ||
                        asset.sector.contains(searchQuery, ignoreCase = true) ||
                        asset.location.contains(searchQuery, ignoreCase = true) ||
                        asset.ipAddress.contains(searchQuery, ignoreCase = true) ||
                        asset.responsibleName.contains(searchQuery, ignoreCase = true)
                }
                .sortedByDescending { asset ->
                    val token = userSector.substringBefore("—").trim()
                    val sectorMatch = token.isNotBlank() && (
                        asset.sector.contains(token, ignoreCase = true) ||
                            asset.location.contains(token, ignoreCase = true)
                        )
                    val userMatch = userName.isNotBlank() && asset.responsibleName.contains(userName, ignoreCase = true)
                    (if (userMatch) 2 else 0) + (if (sectorMatch) 1 else 0)
                }
                .take(15)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sortedAssets.forEach { asset ->
                val isSelected = selectedAsset?.id == asset.id
                Card(
                    onClick = { onSelectAsset(asset) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(selected = isSelected, onClick = { onSelectAsset(asset) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = listOfNotNull(
                                    asset.patrimonyCode.takeIf { it.isNotBlank() },
                                    asset.identification
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildList {
                                add(listOf(asset.type.label, asset.manufacturer, asset.model).filter { it.isNotBlank() }.joinToString(" "))
                                add(asset.displayPlace)
                                if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
                                    add("IP ${asset.ipAddress}")
                                }
                            }.joinToString(" · ")
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepAttachmentsContent(
    attachments: List<PendingAttachment>,
    errorMessage: String?,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onRemove: (PendingAttachment) -> Unit
) {
    Text(
        text = "Adicionar fotos ou documentos",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Anexe prints de erro, fotos do equipamento ou documentos PDF (até 10 MB por arquivo, máximo ${TicketWizardValidator.MAX_ATTACHMENTS_COUNT} arquivos).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onPickImage,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("wizard_add_image_button")
        ) {
            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Foto / Print")
        }
        OutlinedButton(
            onClick = onPickPdf,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("wizard_add_pdf_button")
        ) {
            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("PDF")
        }
    }

    errorMessage?.let { err ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StatusCritical.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, StatusCritical.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = err,
                color = StatusCritical,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    if (attachments.isEmpty()) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "Nenhum arquivo anexado. Você pode avançar sem anexos ou adicionar depois no chamado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            attachments.forEach { item ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (item.mimeType == "application/pdf") Icons.Filled.PictureAsPdf else Icons.Filled.Image,
                            contentDescription = null,
                            tint = TechnicalCyan
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${(item.sizeBytes / 1024).coerceAtLeast(1)} KB · ${item.mimeType.substringAfter("/")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onRemove(item) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remover anexo")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepReviewContent(
    category: TicketCategory?,
    title: String,
    description: String,
    priority: TicketPriority,
    sector: String,
    location: String,
    asset: Asset?,
    attachments: List<PendingAttachment>,
    onJumpToStep: (Int) -> Unit
) {
    Text(
        text = "Revise antes de enviar",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Confira se todas as informações estão corretas. Toque em Editar em qualquer item para ajustar.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReviewItemRow(
                label = "Categoria",
                value = category?.label ?: "Não informada",
                onEdit = { onJumpToStep(1) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            ReviewItemRow(
                label = "Título e descrição",
                value = "$title\n\n$description",
                trailing = { StatusPill(priority.label, ticketPriorityColor(priority)) },
                onEdit = { onJumpToStep(2) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            ReviewItemRow(
                label = "Setor e localização",
                value = "Setor: $sector\nLocal: $location",
                onEdit = { onJumpToStep(3) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            ReviewItemRow(
                label = "Equipamento",
                value = asset?.let {
                    listOfNotNull(
                        it.patrimonyCode.takeIf { p -> p.isNotBlank() },
                        it.identification
                    ).joinToString(" — ")
                } ?: "Não depende de equipamento específico",
                onEdit = { onJumpToStep(4) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            ReviewItemRow(
                label = "Anexos",
                value = if (attachments.isEmpty()) "Nenhum anexo selecionado" else "${attachments.size} arquivo(s) pronto(s) para envio",
                onEdit = { onJumpToStep(5) }
            )
        }
    }
}

@Composable
private fun ReviewItemRow(
    label: String,
    value: String,
    trailing: (@Composable () -> Unit)? = null,
    onEdit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                trailing?.invoke()
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Editar", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun TicketCreatedConfirmationView(
    ticket: Ticket,
    onViewTicket: () -> Unit,
    onDone: () -> Unit
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(StatusResolved.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = StatusResolved,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Chamado registrado!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.testTag("wizard_created_protocol")
            ) {
                Text(
                    text = ticket.protocol,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "A equipe STI do 4º DSup recebeu sua solicitação e você será notificado sobre cada atualização.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onViewTicket,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("wizard_view_created_ticket_button")
            ) {
                Text("Acompanhar Chamado", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onDone,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("wizard_done_button")
            ) {
                Text("Voltar ao Início")
            }
        }
    }
}

private fun suggestCategoryForAsset(type: AssetType): TicketCategory = when (type) {
    AssetType.IMPRESSORA -> TicketCategory.IMPRESSORAS
    AssetType.ROTEADOR, AssetType.SWITCH -> TicketCategory.REDE
    AssetType.DESKTOP, AssetType.NOTEBOOK, AssetType.MONITOR, AssetType.PERIFERICO, AssetType.OUTRO ->
        TicketCategory.HARDWARE
}

private fun categoryIcon(category: TicketCategory): ImageVector = when (category) {
    TicketCategory.HARDWARE -> Icons.Filled.Computer
    TicketCategory.SOFTWARE -> Icons.Filled.Apps
    TicketCategory.REDE -> Icons.Filled.Router
    TicketCategory.IMPRESSORAS -> Icons.Filled.Print
    TicketCategory.SISTEMAS -> Icons.Filled.Dns
    TicketCategory.ACESSO_E_CONTAS -> Icons.Filled.Key
    TicketCategory.TELEFONIA -> Icons.Filled.Phone
    TicketCategory.OUTROS -> Icons.Filled.Category
}

private fun inspectAttachmentUri(context: Context, uri: Uri): PendingAttachment? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.lowercase() ?: "application/octet-stream"
    var displayName = "anexo_${System.currentTimeMillis()}"
    var sizeBytes = -1L
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIdx >= 0) {
                displayName = cursor.getString(nameIdx) ?: displayName
            }
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                sizeBytes = cursor.getLong(sizeIdx)
            }
        }
    }
    if (sizeBytes <= 0L) {
        sizeBytes = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }
    if (sizeBytes <= 0L) {
        sizeBytes = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                var total = 0L
                val buf = ByteArray(8192)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                }
                total
            } ?: -1L
        }.getOrDefault(-1L)
    }
    return PendingAttachment(
        uri = uri,
        displayName = displayName,
        mimeType = mime,
        sizeBytes = sizeBytes
    )
}
