package com.example.core.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.model.Asset
import com.example.domain.model.AssetType
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class QrAssetSnapshot(
    val id: String = "",
    val patrimonyCode: String = "",
    val identification: String = "",
    val typeLabel: String = "",
    val sector: String = "",
    val location: String = "",
    val ipAddress: String = "",
    val responsibleName: String = "",
    val brandModel: String = "",
    val specsSummary: String = "",
    val serialNumber: String = "",
    val statusLabel: String = ""
) {
    val displayPatrimony: String
        get() = patrimonyCode.ifBlank { "Sem patrimônio" }

    val displayPlace: String
        get() = listOf(sector.trim(), location.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")
            .ifBlank { "Seção não informada" }

    val hasRichFields: Boolean
        get() = identification.isNotBlank() ||
            patrimonyCode.isNotBlank() ||
            sector.isNotBlank() ||
            ipAddress.isNotBlank() ||
            responsibleName.isNotBlank()

    fun toAssetOrNull(): Asset? {
        if (identification.isBlank() && id.isBlank()) return null
        val type = AssetType.fromApi(typeLabel)
        return Asset(
            id = id.ifBlank { "qr_${identification.hashCode()}" },
            patrimonyCode = patrimonyCode,
            identification = identification.ifBlank { patrimonyCode.ifBlank { "Equipamento QR" } },
            type = type,
            model = brandModel,
            serialNumber = serialNumber.ifBlank { null },
            sector = sector,
            location = location,
            ipAddress = ipAddress,
            responsibleName = responsibleName,
            specsSummary = specsSummary
        )
    }

    companion object {
        fun fromAsset(asset: Asset): QrAssetSnapshot = QrAssetSnapshot(
            id = asset.id,
            patrimonyCode = asset.patrimonyCode.trim(),
            identification = asset.identification.trim(),
            typeLabel = asset.type.apiValue,
            sector = asset.sector.trim(),
            location = asset.location.trim(),
            ipAddress = if (asset.type.supportsNetworkIp) asset.ipAddress.trim() else "",
            responsibleName = asset.responsibleName.trim(),
            brandModel = listOf(asset.manufacturer.trim(), asset.model.trim())
                .filter { it.isNotBlank() }
                .joinToString(" "),
            specsSummary = asset.specsSummary.trim(),
            serialNumber = asset.serialNumber?.trim().orEmpty(),
            statusLabel = asset.status.apiValue
        )
    }
}

data class QrScanResult(
    val rawPayload: String,
    val matchedAsset: Asset?,
    val snapshot: QrAssetSnapshot?
)

object AssetQrCodec {
    private const val PREFIX = "4dsup://asset/"

    fun encodePayload(assetId: String): String = "$PREFIX${assetId.trim()}"

    fun encodeRichPayload(asset: Asset): String =
        encodeSnapshotPayload(QrAssetSnapshot.fromAsset(asset))

    fun encodeSnapshotPayload(snapshot: QrAssetSnapshot): String {
        val baseId = snapshot.id.trim().ifBlank { "avulso" }
        val params = buildList {
            snapshot.identification.trim().take(48).takeIf { it.isNotBlank() }?.let { add("n" to it) }
            snapshot.typeLabel.trim().take(20).takeIf { it.isNotBlank() }?.let { add("t" to it) }
            snapshot.patrimonyCode.trim().take(24).takeIf { it.isNotBlank() }?.let { add("p" to it) }
            snapshot.sector.trim().take(32).takeIf { it.isNotBlank() }?.let { add("s" to it) }
            snapshot.location.trim().take(32).takeIf { it.isNotBlank() }?.let { add("l" to it) }
            snapshot.ipAddress.trim().take(24).takeIf { it.isNotBlank() }?.let { add("ip" to it) }
            snapshot.responsibleName.trim().take(36).takeIf { it.isNotBlank() }?.let { add("r" to it) }
            snapshot.brandModel.trim().take(36).takeIf { it.isNotBlank() }?.let { add("m" to it) }
            snapshot.specsSummary.trim().take(60).takeIf { it.isNotBlank() }?.let { add("sp" to it) }
            snapshot.serialNumber.trim().take(32).takeIf { it.isNotBlank() }?.let { add("sn" to it) }
            snapshot.statusLabel.trim().take(20).takeIf { it.isNotBlank() }?.let { add("st" to it) }
        }
        if (params.isEmpty()) return encodePayload(baseId)
        val query = params.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, StandardCharsets.UTF_8.name())}"
        }
        return "$PREFIX$baseId?$query"
    }

    fun extractAssetId(rawPayload: String): String? {
        val clean = rawPayload.trim()
        if (!clean.startsWith(PREFIX, ignoreCase = true)) return null
        val pathAndQuery = clean.substring(PREFIX.length)
        val idPart = pathAndQuery.substringBefore('?').trim().trimEnd('/')
        return idPart.takeIf { it.isNotBlank() && !it.equals("avulso", ignoreCase = true) }
    }

    fun extractSnapshot(rawPayload: String): QrAssetSnapshot? {
        val clean = rawPayload.trim()
        if (!clean.startsWith(PREFIX, ignoreCase = true)) return null
        val pathAndQuery = clean.substring(PREFIX.length)
        val idPart = pathAndQuery.substringBefore('?').trim().trimEnd('/')
            .takeUnless { it.equals("avulso", ignoreCase = true) }
            .orEmpty()
        val queryPart = pathAndQuery.substringAfter('?', "")
        if (queryPart.isBlank()) {
            return if (idPart.isNotBlank()) QrAssetSnapshot(id = idPart) else null
        }
        val params = mutableMapOf<String, String>()
        queryPart.split('&').forEach { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = pair.substring(0, eqIdx)
                val rawVal = pair.substring(eqIdx + 1)
                val decoded = runCatching {
                    URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
                }.getOrDefault(rawVal)
                params[key] = decoded
            }
        }
        return QrAssetSnapshot(
            id = idPart,
            patrimonyCode = params["p"].orEmpty(),
            identification = params["n"].orEmpty(),
            typeLabel = params["t"].orEmpty(),
            sector = params["s"].orEmpty(),
            location = params["l"].orEmpty(),
            ipAddress = params["ip"].orEmpty(),
            responsibleName = params["r"].orEmpty(),
            brandModel = params["m"].orEmpty(),
            specsSummary = params["sp"].orEmpty(),
            serialNumber = params["sn"].orEmpty(),
            statusLabel = params["st"].orEmpty()
        )
    }

    fun resolveAsset(rawPayload: String, assets: List<Asset>): Asset? {
        val clean = rawPayload.trim()
        if (clean.isBlank()) return null

        val directId = extractAssetId(clean)
        if (directId != null) {
            assets.firstOrNull { it.id == directId }?.let { return it }
        }

        val snap = extractSnapshot(clean)
        if (snap != null) {
            assets.firstOrNull { asset ->
                (snap.patrimonyCode.isNotBlank() && asset.patrimonyCode.equals(snap.patrimonyCode, ignoreCase = true)) ||
                    (snap.serialNumber.isNotBlank() && !asset.serialNumber.isNullOrBlank() &&
                        asset.serialNumber.equals(snap.serialNumber, ignoreCase = true)) ||
                    (snap.identification.isNotBlank() && asset.identification.equals(snap.identification, ignoreCase = true) &&
                        (snap.sector.isBlank() || asset.sector.equals(snap.sector, ignoreCase = true)))
            }?.let { return it }
        }

        return assets.firstOrNull { asset ->
            (asset.patrimonyCode.isNotBlank() && asset.patrimonyCode.equals(clean, ignoreCase = true)) ||
                (!asset.serialNumber.isNullOrBlank() && asset.serialNumber.equals(clean, ignoreCase = true)) ||
                (asset.ipAddress.isNotBlank() && asset.ipAddress.equals(clean, ignoreCase = true)) ||
                asset.identification.equals(clean, ignoreCase = true)
        }
    }

    fun parseQrPayload(rawPayload: String, assets: List<Asset>): QrScanResult {
        val clean = rawPayload.trim()
        val matched = resolveAsset(clean, assets)
        val snapshot = matched?.let { QrAssetSnapshot.fromAsset(it) } ?: extractSnapshot(clean)
        return QrScanResult(
            rawPayload = clean,
            matchedAsset = matched,
            snapshot = snapshot
        )
    }

    fun extractSearchFallback(rawPayload: String): String {
        val snap = extractSnapshot(rawPayload)
        if (snap != null) {
            return snap.patrimonyCode.ifBlank {
                snap.identification.ifBlank { snap.ipAddress.ifBlank { snap.id } }
            }
        }
        return extractAssetId(rawPayload) ?: rawPayload.trim()
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }

    fun renderStickerBitmap(snapshot: QrAssetSnapshot): Bitmap {
        val width = 940
        val height = 520
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawStickerOnCanvas(canvas, Rect(0, 0, width, height), snapshot)
        return bitmap
    }

    fun exportStickerPngUri(context: Context, asset: Asset): Uri =
        exportStickerPngUri(context, QrAssetSnapshot.fromAsset(asset))

    fun exportStickerPngUri(context: Context, snapshot: QrAssetSnapshot): Uri {
        val dir = File(context.cacheDir, "qr_labels").apply { mkdirs() }
        val rawName = snapshot.id.ifBlank { snapshot.identification.ifBlank { "avulso" } }
        val safeId = rawName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
        val file = File(dir, "etiqueta_${safeId}.png")

        val bitmap = renderStickerBitmap(snapshot)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun exportStickerSheetPdfUri(context: Context, assets: List<Asset>): Uri {
        val dir = File(context.cacheDir, "qr_labels").apply { mkdirs() }
        val file = File(dir, "etiquetas_qr_4dsup_lote.pdf")

        // A4 at 72 dpi = 595 x 842
        val pageWidth = 595
        val pageHeight = 842
        val margin = 22
        val gap = 12
        val cols = 2
        val rows = 4
        val perPage = cols * rows
        val cellWidth = (pageWidth - margin * 2 - gap * (cols - 1)) / cols
        val cellHeight = (pageHeight - margin * 2 - gap * (rows - 1)) / rows

        val pdf = PdfDocument()
        try {
            val chunks = assets.ifEmpty { listOf() }.chunked(perPage)
            chunks.forEachIndexed { pageIndex, pageAssets ->
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                pageAssets.forEachIndexed { idx, asset ->
                    val col = idx % cols
                    val row = idx / cols
                    val left = margin + col * (cellWidth + gap)
                    val top = margin + row * (cellHeight + gap)
                    drawStickerOnCanvas(
                        canvas = canvas,
                        bounds = Rect(left, top, left + cellWidth, top + cellHeight),
                        snapshot = QrAssetSnapshot.fromAsset(asset)
                    )
                }
                pdf.finishPage(page)
            }

            FileOutputStream(file).use { out ->
                pdf.writeTo(out)
            }
        } finally {
            pdf.close()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun drawStickerOnCanvas(
        canvas: Canvas,
        bounds: Rect,
        snapshot: QrAssetSnapshot
    ) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val scale = w / 940f

        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            style = Paint.Style.STROKE
            strokeWidth = (6f * scale).coerceAtLeast(1.5f)
        }
        val pad = 10f * scale
        canvas.drawRect(pad, pad, w - pad, h - pad, borderPaint)

        val headerHeight = 82f * scale
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            style = Paint.Style.FILL
        }
        canvas.drawRect(pad, pad, w - pad, pad + headerHeight, headerPaint)

        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 27f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("4º DSup · STI — IDENTIFICAÇÃO DE MÁQUINA", 30f * scale, pad + 52f * scale, headerTextPaint)

        val qrSizePx = (340f * scale).toInt().coerceAtLeast(140)
        val payload = encodeSnapshotPayload(snapshot)
        val qrBitmap = generateQrBitmap(payload, qrSizePx)
        val qrLeft = (28f * scale).toInt()
        val qrTop = (pad + headerHeight + 24f * scale).toInt()
        val qrRight = qrLeft + (340f * scale).toInt()
        val qrBottom = qrTop + (340f * scale).toInt()
        canvas.drawBitmap(qrBitmap, null, Rect(qrLeft, qrTop, qrRight, qrBottom), null)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 31f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            textSize = 23f * scale
            typeface = Typeface.MONOSPACE
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 23f * scale
        }

        val textX = 392f * scale
        var cursorY = pad + headerHeight + 52f * scale
        val lineStep = 44f * scale

        canvas.drawText(
            snapshot.identification.ifBlank { "Equipamento 4º DSup" }.take(24),
            textX,
            cursorY,
            titlePaint
        )
        cursorY += lineStep

        canvas.drawText("Patrimônio: ${snapshot.displayPatrimony.take(20)}", textX, cursorY, monoPaint)
        cursorY += lineStep

        if (snapshot.typeLabel.isNotBlank()) {
            val typeAndModel = listOf(snapshot.typeLabel, snapshot.brandModel)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            canvas.drawText(typeAndModel.take(30), textX, cursorY, bodyPaint)
            cursorY += lineStep
        }

        canvas.drawText("Seção: ${snapshot.displayPlace.take(28)}", textX, cursorY, bodyPaint)
        cursorY += lineStep

        if (snapshot.ipAddress.isNotBlank()) {
            canvas.drawText("IP: ${snapshot.ipAddress.take(24)}", textX, cursorY, monoPaint)
            cursorY += lineStep
        }

        val holder = snapshot.responsibleName.ifBlank { "Disponível / Seção" }
        canvas.drawText("Posse: ${holder.take(26)}", textX, cursorY, bodyPaint)
        cursorY += lineStep

        if (snapshot.specsSummary.isNotBlank() && cursorY < h - 36f * scale) {
            canvas.drawText(snapshot.specsSummary.take(32), textX, cursorY, bodyPaint)
            cursorY += lineStep
        }

        val footerText = if (snapshot.id.isNotBlank()) {
            "Leia no app Help Desk • ID ${snapshot.id.take(14)}"
        } else {
            "Leia no app Help Desk 4º DSup"
        }
        canvas.drawText(footerText, textX, h - 26f * scale, monoPaint)

        canvas.restore()
    }
}
