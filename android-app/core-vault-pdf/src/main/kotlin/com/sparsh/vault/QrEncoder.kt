package com.sparsh.vault

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.sparsh.dsp.FhirBundleBuilder
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.ScreeningReport

data class EncodedQr(
    val matrix: BitMatrix,
    val payload: String,
    val version: Int,
    val ecc: ErrorCorrectionLevel
)

/**
 * FR-10 Offline FHIR R4 QR Encoder (Section 4.6).
 *
 * Ladder:
 * 1. ECC M, margin 4, accept if QR version <= 33 (matrix side <= 149 + 8 = 157).
 * 2. ECC L, margin 4, accept if QR version <= 33.
 * 3. Drop optional Observations 1..4 in order and retry steps 1–2.
 */
class QrEncoder {

    companion object {
        const val MAX_QR_VERSION = 33
        const val MARGIN = 4
        // Version v has (21 + 4*(v-1)) modules; with quiet zone MARGIN*2 = 8, v33 has 149 + 8 = 157 modules.
        fun versionFromMatrixSide(sideWithMargin: Int): Int =
            ((sideWithMargin - 2 * MARGIN - 21) / 4) + 1
    }

    fun encode(payload: String): Outcome<EncodedQr> {
        val writer = QRCodeWriter()
        for (ecc in listOf(ErrorCorrectionLevel.M, ErrorCorrectionLevel.L)) {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ecc,
                EncodeHintType.MARGIN to MARGIN
            )
            try {
                // Passing size = 0 yields the native 1-pixel-per-module BitMatrix
                val matrix = writer.encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints)
                val ver = versionFromMatrixSide(matrix.width)
                if (ver <= MAX_QR_VERSION) {
                    return Outcome.Ok(EncodedQr(matrix, payload, ver, ecc))
                }
            } catch (_: Throwable) {
                // Try next level
            }
        }
        return Outcome.Unavailable("QR_OVERSIZED", "Payload exceeds QR version 33 capacity")
    }

    fun encodeReport(report: ScreeningReport, gender: String): Outcome<EncodedQr> {
        // First try the already-stored fhirR4Json (dropOptional = 0)
        val firstPayload = FhirBundleBuilder.qrPayload(report.fhirR4Json)
        val firstRes = encode(firstPayload)
        if (firstRes is Outcome.Ok) return firstRes

        // Ladder step 3: progressively drop optional observations (1..4)
        for (drop in 1..4) {
            val bundle = FhirBundleBuilder.build(report, gender, dropOptional = drop)
            val payload = FhirBundleBuilder.qrPayload(bundle)
            val res = encode(payload)
            if (res is Outcome.Ok) return res
        }
        return Outcome.Unavailable("QR_OVERSIZED", "Bundle could not fit in QR version <= 33")
    }

    fun renderBitmap(matrix: BitMatrix, targetPx: Int): Bitmap {
        val w = matrix.width
        val h = matrix.height
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                pixels[rowOff + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return Bitmap.createScaledBitmap(bmp, targetPx, targetPx, false).also {
            if (it !== bmp) bmp.recycle()
        }
    }

    fun renderReportBitmap(report: ScreeningReport, gender: String, targetPx: Int): Bitmap? {
        val res = encodeReport(report, gender)
        return if (res is Outcome.Ok) renderBitmap(res.value.matrix, targetPx) else null
    }
}
