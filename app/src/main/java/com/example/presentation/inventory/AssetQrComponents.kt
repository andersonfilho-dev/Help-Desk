package com.example.presentation.inventory

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.assetStatusColor
import com.example.core.qr.AssetQrCodec
import com.example.core.qr.QrAssetSnapshot
import com.example.core.qr.QrScanResult
import com.example.domain.model.Asset
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun AssetQrLabelDialog(
    asset: Asset,
    onDismiss: () -> Unit
) {
    AssetQrLabelDialog(
        snapshot = QrAssetSnapshot.fromAsset(asset),
        onDismiss = onDismiss
    )
}

@Composable
fun AssetQrLabelDialog(
    snapshot: QrAssetSnapshot,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val payload = remember(snapshot) { AssetQrCodec.encodeSnapshotPayload(snapshot) }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, payload) {
        value = withContext(Dispatchers.Default) {
            AssetQrCodec.generateQrBitmap(payload, 512)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.QrCode2, contentDescription = null, tint = TechnicalCyan)
                Text("Etiqueta QR do Equipamento")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(2.dp, NavyDeep),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = NavyDeep,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "4º DSup · STI — IDENTIFICAÇÃO TI",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)
                            )
                        }
                        val bmp = qrBitmap
                        if (bmp == null) {
                            Box(
                                modifier = Modifier.size(188.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = NavyDeep)
                            }
                        } else {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = stringResource(R.string.cd_qr_label),
                                modifier = Modifier.size(196.dp)
                            )
                        }
                        Text(
                            text = snapshot.identification.ifBlank { "Equipamento 4º DSup" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = buildString {
                                append(snapshot.displayPatrimony)
                                if (snapshot.typeLabel.isNotBlank()) {
                                    append(" · ")
                                    append(snapshot.typeLabel)
                                }
                                append("\n")
                                append(snapshot.displayPlace)
                                if (snapshot.ipAddress.isNotBlank()) {
                                    append("\nIP: ${snapshot.ipAddress}")
                                }
                                if (snapshot.responsibleName.isNotBlank()) {
                                    append("\nCom: ${snapshot.responsibleName}")
                                }
                                if (snapshot.specsSummary.isNotBlank()) {
                                    append("\n${snapshot.specsSummary}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = Color(0xFF334155),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Text(
                    text = "Este QR Code já carrega os dados da máquina (identificação, seção, IP e responsável). Ao ler em uma ocorrência, o chamado e o técnico recebem tudo pronto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    runCatching {
                        val uri = AssetQrCodec.exportStickerPngUri(context, snapshot)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(
                                Intent.EXTRA_SUBJECT,
                                "Etiqueta QR — ${snapshot.identification.ifBlank { snapshot.displayPatrimony }}"
                            )
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(shareIntent, "Compartilhar / Imprimir Etiqueta QR")
                        )
                    }
                },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("qr_label_share_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Compartilhar / Imprimir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}

@Composable
fun ScannedAssetSummaryDialog(
    scanResult: QrScanResult,
    canManageInventory: Boolean,
    relatedOpenTicketsCount: Int = 0,
    maintenanceCount: Int = 0,
    onOpenTicketForAsset: (Asset) -> Unit,
    onShowQrLabel: (QrAssetSnapshot) -> Unit,
    onRegisterMaintenance: ((Asset) -> Unit)? = null,
    onRegisterNewAsset: ((QrAssetSnapshot?) -> Unit)? = null,
    onOpenTicketWithManualCode: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val asset = scanResult.matchedAsset
    val snapshot = scanResult.snapshot
    val effectiveAsset = asset ?: snapshot?.toAssetOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconBadge(
                    icon = if (effectiveAsset != null) Icons.Filled.Computer else Icons.Filled.QrCodeScanner,
                    tint = if (asset != null) StatusResolved else TechnicalCyan,
                    containerSize = 36.dp,
                    iconSize = 20.dp,
                    shape = RoundedCornerShape(10.dp)
                )
                Column {
                    Text(
                        text = when {
                            asset != null -> "Máquina Identificada"
                            snapshot?.hasRichFields == true -> "Dados Lidos do QR Code"
                            else -> "Código QR Lido"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            asset != null -> "Sincronizada com o inventário 4º DSup"
                            snapshot?.hasRichFields == true -> "Leitura offline via etiqueta QR"
                            else -> "Não encontrado no inventário cadastrado"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (asset != null) {
                    MachineXRayCard(
                        asset = asset,
                        openTicketsCount = relatedOpenTicketsCount,
                        maintenanceCount = maintenanceCount
                    )
                } else if (snapshot != null && snapshot.hasRichFields) {
                    SnapshotXRayCard(snapshot = snapshot)
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StatusWaiting.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, StatusWaiting.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Código lido:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = AssetQrCodec.extractSearchFallback(scanResult.rawPayload),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Este código ainda não está vinculado a uma máquina cadastrada.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (snapshot != null && (asset != null || snapshot.hasRichFields)) {
                    OutlinedButton(
                        onClick = { onShowQrLabel(snapshot) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scanned_asset_view_qr_button")
                    ) {
                        Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ver / Compartilhar Etiqueta QR")
                    }
                }

                if (asset != null && canManageInventory && onRegisterMaintenance != null) {
                    OutlinedButton(
                        onClick = { onRegisterMaintenance(asset) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scanned_asset_maintenance_button")
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Registrar Manutenção")
                    }
                }

                if (asset == null && canManageInventory && onRegisterNewAsset != null) {
                    OutlinedButton(
                        onClick = { onRegisterNewAsset(snapshot) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scanned_asset_register_button")
                    ) {
                        Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cadastrar Máquina no Inventário")
                    }
                }
            }
        },
        confirmButton = {
            if (effectiveAsset != null) {
                Button(
                    onClick = { onOpenTicketForAsset(effectiveAsset) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scanned_asset_open_ticket_button")
                ) {
                    Icon(Icons.Filled.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir Chamado")
                }
            } else if (onOpenTicketWithManualCode != null) {
                Button(
                    onClick = { onOpenTicketWithManualCode(AssetQrCodec.extractSearchFallback(scanResult.rawPayload)) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scanned_code_open_ticket_button")
                ) {
                    Icon(Icons.Filled.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir Chamado")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}

@Composable
fun MachineXRayCard(
    asset: Asset,
    openTicketsCount: Int = 0,
    maintenanceCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val statusColor = assetStatusColor(asset.status)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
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
                Text(
                    text = asset.displayPatrimony,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                StatusPill(text = asset.status.apiValue, color = statusColor)
            }
            Text(
                text = asset.identification,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            val modelLine = listOfNotNull(
                asset.type.label,
                listOf(asset.manufacturer, asset.model).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            Text(
                text = modelLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            InfoIconLine(
                icon = Icons.Filled.LocationOn,
                label = "Seção / Local",
                value = asset.displayPlace,
                tint = TechnicalCyan
            )
            if (asset.type.supportsNetworkIp) {
                InfoIconLine(
                    icon = Icons.Filled.Lan,
                    label = "Endereço IP",
                    value = asset.ipAddress.ifBlank { "Não informado" },
                    tint = BrassGold,
                    monospace = asset.ipAddress.isNotBlank()
                )
            }
            InfoIconLine(
                icon = Icons.Filled.Person,
                label = asset.type.responsibleLabel,
                value = asset.responsibleName.ifBlank { "Disponível / Seção" },
                tint = MaterialTheme.colorScheme.primary
            )
            if (asset.specsSummary.isNotBlank()) {
                InfoIconLine(
                    icon = Icons.Filled.Computer,
                    label = "Configuração",
                    value = asset.specsSummary,
                    tint = TechnicalCyan
                )
            }
            if (!asset.serialNumber.isNullOrBlank()) {
                Text(
                    text = "Série: ${asset.serialNumber} • Conservação: ${asset.conditionState.apiValue}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Conservação: ${asset.conditionState.apiValue}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (openTicketsCount > 0 || maintenanceCount > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (openTicketsCount > 0) {
                        StatusPill(
                            text = "$openTicketsCount chamado(s) ativo(s)",
                            color = StatusWaiting
                        )
                    }
                    if (maintenanceCount > 0) {
                        StatusPill(
                            text = "$maintenanceCount manutenção(ões)",
                            color = TechnicalCyan
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotXRayCard(snapshot: QrAssetSnapshot) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, TechnicalCyan.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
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
                Text(
                    text = snapshot.displayPatrimony,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (snapshot.typeLabel.isNotBlank()) {
                    StatusPill(text = snapshot.typeLabel, color = TechnicalCyan)
                }
            }
            Text(
                text = snapshot.identification.ifBlank { "Equipamento identificado por QR" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (snapshot.brandModel.isNotBlank()) {
                Text(
                    text = snapshot.brandModel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoIconLine(
                icon = Icons.Filled.LocationOn,
                label = "Seção / Local",
                value = snapshot.displayPlace,
                tint = TechnicalCyan
            )
            if (snapshot.ipAddress.isNotBlank()) {
                InfoIconLine(
                    icon = Icons.Filled.Lan,
                    label = "Endereço IP",
                    value = snapshot.ipAddress,
                    tint = BrassGold,
                    monospace = true
                )
            }
            if (snapshot.responsibleName.isNotBlank()) {
                InfoIconLine(
                    icon = Icons.Filled.Person,
                    label = "Com quem está",
                    value = snapshot.responsibleName,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (snapshot.specsSummary.isNotBlank()) {
                InfoIconLine(
                    icon = Icons.Filled.Computer,
                    label = "Configuração",
                    value = snapshot.specsSummary,
                    tint = TechnicalCyan
                )
            }
        }
    }
}

@Composable
private fun InfoIconLine(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    monospace: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = if (monospace) {
                    MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono)
                } else {
                    MaterialTheme.typography.bodySmall
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun QrScannerDialog(
    title: String = "Ler QR Code do Equipamento",
    onCodeScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    val scanHandled = remember { AtomicBoolean(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        }
    }

    val reader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(
                        BarcodeFormat.QR_CODE,
                        BarcodeFormat.CODE_128,
                        BarcodeFormat.CODE_39,
                        BarcodeFormat.EAN_13,
                        BarcodeFormat.DATA_MATRIX
                    ),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
    }

    DisposableEffect(cameraController, analysisExecutor) {
        onDispose {
            runCatching { cameraController.clearImageAnalysisAnalyzer() }
            runCatching { cameraController.unbind() }
            runCatching { analysisExecutor.shutdown() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = TechnicalCyan)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasCameraPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    controller = cameraController
                                    val mainExecutor = ContextCompat.getMainExecutor(ctx)
                                    cameraController.setImageAnalysisAnalyzer(
                                        analysisExecutor
                                    ) { imageProxy ->
                                        try {
                                            if (scanHandled.get()) return@setImageAnalysisAnalyzer
                                            val decoded = decodeBarcodeFromYuv(imageProxy, reader)
                                            if (!decoded.isNullOrBlank() && scanHandled.compareAndSet(false, true)) {
                                                mainExecutor.execute {
                                                    onCodeScanned(decoded)
                                                }
                                            }
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                    cameraController.bindToLifecycle(lifecycleOwner)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(168.dp)
                                .border(2.dp, TechnicalCyan, RoundedCornerShape(16.dp))
                        )
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                runCatching { cameraController.enableTorch(next) }
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .testTag("qr_scanner_torch_button")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                                contentDescription = if (torchEnabled) "Desligar lanterna" else "Ligar lanterna",
                                tint = Color.White
                            )
                        }
                    }
                    Text(
                        text = "Aponte a câmera para o QR Code ou código de barras da máquina.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.camera_permission_rationale),
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedButton(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("qr_scanner_retry_permission")
                            ) {
                                Text("Permitir Câmera")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("Ou digite o código / patrimônio / IP") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_scanner_manual_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = manualCode.trim()
                    if (trimmed.isNotEmpty()) {
                        onCodeScanned(trimmed)
                    }
                },
                enabled = manualCode.trim().length >= 2,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("qr_scanner_manual_confirm")
            ) {
                Text("Buscar Código")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun decodeBarcodeFromYuv(
    imageProxy: ImageProxy,
    reader: MultiFormatReader
): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return null

    val rowStride = plane.rowStride
    val buffer = plane.buffer.duplicate().apply { rewind() }
    val yData = ByteArray(width * height)

    if (rowStride == width) {
        buffer.get(yData, 0, minOf(buffer.remaining(), yData.size))
    } else {
        val rowBuffer = ByteArray(rowStride)
        for (row in 0 until height) {
            val remaining = buffer.remaining()
            if (remaining <= 0) break
            val toRead = minOf(rowStride, remaining)
            buffer.get(rowBuffer, 0, toRead)
            System.arraycopy(rowBuffer, 0, yData, row * width, minOf(width, toRead))
        }
    }

    val attempts = listOf(
        yData to (width to height),
        rotate90Clockwise(yData, width, height) to (height to width)
    )

    for ((bytes, dims) in attempts) {
        val (w, h) = dims
        val source = PlanarYUVLuminanceSource(bytes, w, h, 0, 0, w, h, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val text = runCatching {
            reader.decodeWithState(bitmap).text?.trim()
        }.getOrNull()
        reader.reset()
        if (!text.isNullOrBlank()) {
            return text
        }
    }
    return null
}

private fun rotate90Clockwise(data: ByteArray, width: Int, height: Int): ByteArray {
    val rotated = ByteArray(data.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            rotated[x * height + (height - y - 1)] = data[y * width + x]
        }
    }
    return rotated
}
