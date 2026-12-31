package com.example.core.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.model.Asset
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream

object AssetQrCodec {
    private const val PREFIX = "4dsup://asset/"

    fun encodePayload(assetId: String): String = "$PREFIX${assetId.trim()}"

    fun extractAssetId(rawPayload: String): String? {
        val clean = rawPayload.trim()
        if (!clean.startsWith(PREFIX, ignoreCase = true)) return null
        return clean.substring(PREFIX.length).trim().trimEnd('/').takeIf { it.isNotBlank() }
    }

    fun resolveAsset(rawPayload: String, assets: List<Asset>): Asset? {
        val clean = rawPayload.trim()
        if (clean.isBlank()) return null

        val directId = extractAssetId(clean)
        if (directId != null) {
            assets.firstOrNull { it.id == directId }?.let { return it }
        }

        return assets.firstOrNull { asset ->
            (asset.patrimonyCode.isNotBlank() && asset.patrimonyCode.equals(clean, ignoreCase = true)) ||
                (!asset.serialNumber.isNullOrBlank() && asset.serialNumber.equals(clean, ignoreCase = true)) ||
                asset.identification.equals(clean, ignoreCase = true)
        }
    }

    fun extractSearchFallback(rawPayload: String): String {
        return extractAssetId(rawPayload) ?: rawPayload.trim()
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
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

    fun exportStickerPngUri(context: Context, asset: Asset): Uri {
        val dir = File(context.cacheDir, "qr_labels").apply { mkdirs() }
        val safeId = asset.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val file = File(dir, "etiqueta_${safeId}.png")

        val width = 900
        val height = 480
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        canvas.drawRect(12f, 12f, width - 12f, height - 12f, borderPaint)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            style = Paint.Style.FILL
        }
        canvas.drawRect(12f, 12f, width - 12f, 88f, headerPaint)

        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("4º DSup · STI — IDENTIFICAÇÃO DE EQUIPAMENTO", 34f, 60f, headerTextPaint)

        val qrSize = 330
        val qrBitmap = generateQrBitmap(encodePayload(asset.id), qrSize)
        val qrDest = Rect(34, 114, 34 + qrSize, 114 + qrSize)
        canvas.drawBitmap(qrBitmap, null, qrDest, null)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F2342")
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 25f
        }

        val textX = 392f
        canvas.drawText(asset.identification.take(24), textX, 152f, titlePaint)
        canvas.drawText("Patrimônio: ${asset.displayPatrimony}", textX, 200f, monoPaint)
        canvas.drawText("Tipo: ${asset.type.label}", textX, 246f, bodyPaint)
        canvas.drawText("Seção: ${asset.displayPlace.take(28)}", textX, 290f, bodyPaint)
        if (asset.type.supportsNetworkIp && asset.ipAddress.isNotBlank()) {
            canvas.drawText("IP: ${asset.ipAddress}", textX, 334f, monoPaint)
        }
        val holder = asset.responsibleName.ifBlank { "Disponível / Seção" }
        canvas.drawText("Posse: ${holder.take(26)}", textX, 382f, bodyPaint)
        canvas.drawText("ID: ${asset.id.take(20)}", textX, 430f, monoPaint)

        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
