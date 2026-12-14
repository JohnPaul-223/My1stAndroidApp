package com.example.familylocator.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.familylocator.model.UserProfile
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
data class PairingQrPayload(
    val type: String = "family_locator_pair",
    val userId: String,
    val pairingCode: String,
    val name: String,
    val colorHex: String = "#42A5F5"
)

object QrCodeGenerator {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodePayload(profile: UserProfile): String {
        val payload = PairingQrPayload(
            userId = profile.id,
            pairingCode = profile.pairingCode,
            name = profile.name.ifBlank { "Family User" },
            colorHex = profile.colorHex
        )
        return json.encodeToString(payload)
    }

    fun parsePayload(rawContent: String): PairingQrPayload? {
        val trimmed = rawContent.trim()
        if (trimmed.isBlank()) return null

        // Try JSON QR payload first
        if (trimmed.startsWith("{")) {
            try {
                val parsed = json.decodeFromString<PairingQrPayload>(trimmed)
                if (parsed.pairingCode.isNotBlank()) return parsed
            } catch (_: Exception) {
                // Fall through to plain code handling
            }
        }

        // Plain code fallback (e.g. FL-8K4P2M or PAIR-8924)
        val cleanCode = trimmed.uppercase()
        return PairingQrPayload(
            userId = "partner_${cleanCode.lowercase().replace("-", "_")}",
            pairingCode = cleanCode,
            name = "Partner ($cleanCode)"
        )
    }

    /**
     * Generates a real, ISO-standard scannable QR Code bitmap using ZXing.
     */
    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    /**
     * Decodes a QR code from an image URI picked from gallery or received from another app.
     */
    fun decodeQrFromUri(context: Context, uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val bitmap = BitmapFactory.decodeStream(inputStream)
            inputStream.close()
            if (bitmap == null) return null

            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val result = MultiFormatReader().decode(binaryBitmap)
            result.text
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Renders a branded shareable QR card image and launches Android Share Sheet so the user
     * can send their QR code to another user via any messaging app.
     */
    fun shareQrCodeImage(context: Context, profile: UserProfile) {
        val qrContent = encodePayload(profile)
        val qrSize = 600
        val qrBitmap = generateQrBitmap(qrContent, qrSize)

        val cardWidth = 720
        val cardHeight = 900
        val cardBitmap = Bitmap.createBitmap(cardWidth, cardHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cardBitmap)
        canvas.drawColor(Color.WHITE)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2563EB")
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val displayName = profile.name.ifBlank { "SafePath User" }
        canvas.drawText(displayName, cardWidth / 2f, 80f, titlePaint)
        canvas.drawText("Scan QR in SafePath to share live location", cardWidth / 2f, 125f, subtitlePaint)
        canvas.drawBitmap(qrBitmap, (cardWidth - qrSize) / 2f, 165f, null)
        canvas.drawText("Code: ${profile.pairingCode}", cardWidth / 2f, 835f, codePaint)

        val qrDir = File(context.cacheDir, "qr_codes").apply { mkdirs() }
        val file = File(qrDir, "safepath_qr.png")
        FileOutputStream(file).use { out ->
            cardBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Scan this QR code in SafePath (or enter code ${profile.pairingCode}) to connect and share live locations with $displayName."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Send Pairing QR Code"))
    }
}
