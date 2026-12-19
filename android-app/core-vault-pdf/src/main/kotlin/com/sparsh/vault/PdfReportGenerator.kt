package com.sparsh.vault

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.StatFs
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.DnsSymptomChecker
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.IdrsBand
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.TrendPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * FR-07 Editorial One-Page A4 Clinical Screening Report Generator.
 *
 * - PageInfo: 595 x 842 PostScript points; vector canvas scaled from 1240 x 1754 precision grid.
 * - Bundled Noto Sans Devanagari rendered via StaticLayout for crisp Hindi typography.
 * - Preserves deterministic metrics, 6-month CI trend curve, EO/EC Romberg sway polar ellipse,
 *   bilingual care checklist, SHA-256 checksum, and offline SPARSH1 Base45+zlib FHIR R4 QR code.
 */
class PdfReportGenerator(
    private val context: Context,
    private val qr: QrEncoder = QrEncoder()
) {
    companion object {
        const val PAGE_PT_W = 595
        const val PAGE_PT_H = 842
        const val GRID_W = 1240f
        const val GRID_H = 1754f
        const val MIN_FREE_STORAGE_BYTES = 20L * 1024L * 1024L

        // Refined Porcelain + Obsidian clinical palette matching the mobile UI
        private val COL_OBSIDIAN = Color.parseColor("#0B1424")
        private val COL_OBSIDIAN_DEEP = Color.parseColor("#13233E")
        private val COL_INK = Color.parseColor("#0F172A")
        private val COL_SLATE = Color.parseColor("#475569")
        private val COL_MUTED = Color.parseColor("#64748B")
        private val COL_FAINT = Color.parseColor("#94A3B8")
        private val COL_HAIRLINE = Color.parseColor("#E2E8F0")
        private val COL_CARD_BORDER = Color.parseColor("#D6DEE8")
        private val COL_SURFACE = Color.parseColor("#F7F9FC")
        private val COL_SURFACE_ALT = Color.parseColor("#EEF2F7")

        private val COL_ROYAL = Color.parseColor("#1D4ED8")
        private val COL_INDIGO = Color.parseColor("#4338CA")
        private val COL_SAPPHIRE = Color.parseColor("#0284C7")
        private val COL_EMERALD = Color.parseColor("#059669")
        private val COL_EMERALD_BRIGHT = Color.parseColor("#34D399")
        private val COL_AMBER = Color.parseColor("#D97706")
        private val COL_CORAL = Color.parseColor("#DC2626")

        private const val MARGIN_X = 56f
        private const val CONTENT_W = GRID_W - MARGIN_X * 2f // 1128f
        private const val RIGHT_X = GRID_W - MARGIN_X // 1184f
    }

    suspend fun generate(
        report: ScreeningReport,
        profile: PatientProfile,
        calibration: CalibrationProfile?,
        trend: List<TrendPoint>
    ): Outcome<File> = withContext(Dispatchers.IO) {
        val reportsDir = File(context.filesDir, "reports").apply { mkdirs() }
        val availBytes = try {
            StatFs(reportsDir.absolutePath).availableBytes
        } catch (_: Throwable) {
            MIN_FREE_STORAGE_BYTES + 1
        }
        if (availBytes < MIN_FREE_STORAGE_BYTES) {
            return@withContext Outcome.Unavailable("PDF_WRITE_FAILED", "Low storage (< 20 MB)")
        }

        val devanagariTypeface: Typeface = try {
            ResourcesCompat.getFont(context, R.font.noto_sans_devanagari_regular) ?: Typeface.SANS_SERIF
        } catch (_: Throwable) {
            Typeface.SANS_SERIF
        }
        val sans = Typeface.SANS_SERIF
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL) ?: sans
        val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        val mono = Typeface.MONOSPACE

        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_PT_W, PAGE_PT_H, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            val scale = PAGE_PT_W.toFloat() / GRID_W
            canvas.save()
            canvas.scale(scale, scale)

            canvas.drawColor(Color.WHITE)

            drawMasthead(canvas, report, sans, medium, bold, serif)
            drawPatientStrip(canvas, report, profile, calibration, sans, medium, bold)
            drawExecutiveRingsRow(canvas, report, sans, medium, bold)
            drawBiophysicsGrid(canvas, report, profile, sans, medium, bold)
            drawVisualsRow(canvas, report, trend, sans, medium, bold)
            drawFlagsStrip(canvas, report, sans, medium, bold)
            drawCarePlansRow(canvas, report, sans, medium, bold, devanagariTypeface)
            drawVerificationFooter(canvas, report, profile, sans, medium, bold, mono)
            drawPageFooter(canvas, sans, medium)

            if (report.isSampleRecord || profile.isSampleDemoProfile) {
                drawSampleWatermark(canvas, bold)
            }

            canvas.restore()
            doc.finishPage(page)

            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(report.timestampMs))
            val shortSid = report.sessionId.take(8)
            val outFile = File(reportsDir, "Sparsh_${stamp}_${shortSid}.pdf")
            FileOutputStream(outFile).use { fos ->
                doc.writeTo(fos)
            }
            Outcome.Ok(outFile)
        } catch (t: Throwable) {
            Outcome.Unavailable("PDF_WRITE_FAILED", t.message ?: "write failed")
        } finally {
            try {
                doc.close()
            } catch (_: Throwable) {
            }
        }
    }

    /** Edge-to-edge Obsidian editorial masthead with exact Sparsh damped-wave mark. */
    private fun drawMasthead(
        c: Canvas,
        report: ScreeningReport,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface,
        serif: Typeface
    ) {
        val headerH = 172f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, GRID_W, headerH,
                intArrayOf(COL_OBSIDIAN, COL_OBSIDIAN_DEEP, Color.parseColor("#0D1C34")),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, GRID_W, headerH, bg)

        // Subtle decorative sapphire & emerald concentric wave arcs on right of masthead
        val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        val originX = GRID_W - 120f
        val originY = headerH * 0.52f
        for ((r, alpha, col) in listOf(
            Triple(95f, 26, Color.parseColor("#60A5FA")),
            Triple(165f, 18, Color.parseColor("#60A5FA")),
            Triple(235f, 12, COL_EMERALD_BRIGHT),
            Triple(310f, 8, Color.WHITE)
        )) {
            arcP.color = tintWithAlpha(col, alpha)
            c.drawCircle(originX, originY, r, arcP)
        }

        // Bottom hairline accent bar (emerald -> sapphire)
        val accentBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, headerH, GRID_W, headerH,
                intArrayOf(COL_EMERALD_BRIGHT, COL_SAPPHIRE, COL_INDIGO),
                null,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, headerH - 4f, GRID_W, headerH, accentBar)

        // Sparsh brand logo tile (matches launcher damped waveform icon)
        drawSparshBrandMark(c, MARGIN_X, 46f, 80f)

        // Wordmark + descriptor
        c.drawText("Sparsh", 156f, 88f, paint(Color.WHITE, 42f, serif))
        c.drawText(
            "CLINICAL FOOT SCREENING REPORT",
            158f,
            114f,
            paint(Color.parseColor("#93C5FD"), 13.5f, bold).apply { letterSpacing = 0.14f }
        )
        c.drawText(
            "Vibrotactile sensitivity · Postural sway · Offline bilingual summary",
            158f,
            137f,
            paint(Color.parseColor("#CBD5E1"), 14.5f, sans)
        )

        // Right metadata block + screening-only pill
        val pillW = 304f
        val pillLeft = RIGHT_X - pillW
        val pillRect = RectF(pillLeft, 44f, RIGHT_X, 74f)
        c.drawRoundRect(pillRect, 15f, 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(Color.WHITE, 26) })
        c.drawRoundRect(pillRect, 15f, 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintWithAlpha(Color.WHITE, 64); style = Paint.Style.STROKE; strokeWidth = 1f
        })
        c.drawCircle(pillLeft + 18f, 59f, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_EMERALD_BRIGHT })
        c.drawText(
            "SCREENING ONLY · NOT A DIAGNOSIS",
            pillLeft + 30f,
            63.5f,
            paint(Color.WHITE, 11.5f, bold).apply { letterSpacing = 0.06f }
        )

        val dateStr = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US).format(Date(report.timestampMs))
        val rp = paint(Color.WHITE, 16f, medium).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(dateStr, RIGHT_X, 108f, rp)
        c.drawText(
            "Session ${report.sessionId.take(8).uppercase(Locale.US)}  ·  Offline · 0 B sent",
            RIGHT_X,
            132f,
            paint(Color.parseColor("#94A3B8"), 13.5f, sans).apply { textAlign = Paint.Align.RIGHT }
        )
    }

    /** Patient identity row with semantic IWGDF risk pill & optional sample tag. */
    private fun drawPatientStrip(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        cal: CalibrationProfile?,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val top = 192f
        c.drawText(
            "PATIENT PROFILE",
            MARGIN_X,
            top + 14f,
            paint(COL_MUTED, 11.5f, bold).apply { letterSpacing = 0.12f }
        )
        val nameText = "${profile.displayName}"
        val namePaint = paint(COL_INK, 28f, bold)
        c.drawText(nameText, MARGIN_X, top + 48f, namePaint)

        if (report.isSampleRecord || profile.isSampleDemoProfile) {
            val tagX = MARGIN_X + namePaint.measureText(nameText) + 14f
            drawPill(c, tagX, top + 24f, "SAMPLE DATA", COL_AMBER, tintWithAlpha(COL_AMBER, 26), bold, 11f)
        }

        val metaSex = if (profile.sex == "F") "Female" else "Male"
        val dmTag = if (profile.isKnownDiabetic) "Known diabetes" else "No prior diabetes diagnosis"
        val calLine = if (cal != null) {
            "${cal.deviceModel} · API ${cal.androidApi} · IMU ${fmt(cal.imuActualHz, 0)} Hz · DZ ${cal.deadzoneAmpMin}"
        } else {
            "Saved session calibration"
        }
        c.drawText(
            "${profile.ageYears} yrs · $metaSex · $dmTag · $calLine",
            MARGIN_X,
            top + 73f,
            paint(COL_SLATE, 14f, sans)
        )

        // Right semantic IWGDF Tier pill box
        val tierColor = when (report.iwgdfTier) {
            IwgdfScreeningTier.TIER_0_VERY_LOW -> COL_EMERALD
            IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> COL_AMBER
            IwgdfScreeningTier.TIER_3_HIGH -> COL_CORAL
        }
        val boxW = 368f
        val boxX = RIGHT_X - boxW
        val boxRect = RectF(boxX, top + 4f, RIGHT_X, top + 74f)
        c.drawRoundRect(boxRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(tierColor, 20) })
        c.drawRoundRect(boxRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintWithAlpha(tierColor, 110); style = Paint.Style.STROKE; strokeWidth = 1.2f
        })
        c.drawCircle(boxX + 24f, top + 30f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tierColor })
        c.drawText(tierTitle(report.iwgdfTier), boxX + 40f, top + 36f, paint(tierColor, 20f, bold))

        val borderline = report.sensory.reliabilityGrade == ReliabilityGrade.RELIABLE &&
            report.sensory.provisionalVeqv in 15.0f..24.99f
        val interval = ClinicalFusion.screenIntervalText(report.iwgdfTier, borderline)
        c.drawText(
            interval.take(48),
            boxX + 40f,
            top + 59f,
            paint(COL_SLATE, 12.5f, medium)
        )

        // Bottom hairline divider
        c.drawLine(MARGIN_X, top + 90f, RIGHT_X, top + 90f, strokePaint(COL_HAIRLINE, 1.2f))
    }

    /** Executive 3-ring summary row + MDRF IDRS segmented bar gauge. */
    private fun drawExecutiveRingsRow(
        c: Canvas,
        report: ScreeningReport,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val y = 300f
        val h = 186f
        val gap = 16f
        val ringCardW = 736f
        val idrsCardW = CONTENT_W - ringCardW - gap

        // Left: 3 crisp vector rings inside serene porcelain card
        drawCard(c, MARGIN_X, y, ringCardW, h, Color.WHITE, COL_CARD_BORDER, 16f)
        c.drawText(
            "THREE-AXIS SCREENING SNAPSHOT",
            MARGIN_X + 22f,
            y + 26f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )

        val s = report.sensory
        val sensNotRun = s.activeTrialsCount == 0 && s.reliabilityGrade == ReliabilityGrade.INCOMPLETE
        val overV = maxOf(s.deviceMaxVeqv, s.provisionalVeqv)
        val sensColor = when {
            sensNotRun -> COL_FAINT
            s.aboveDeviceRange || s.provisionalVeqv >= 25f -> COL_CORAL
            s.provisionalVeqv >= 15f -> COL_AMBER
            else -> COL_EMERALD
        }
        val sensFrac = when {
            sensNotRun -> 0f
            s.aboveDeviceRange -> 0.14f
            else -> (1f - (s.provisionalVeqv / 40f).coerceIn(0f, 0.90f))
        }
        val sensVal = when {
            sensNotRun -> "N/A"
            s.aboveDeviceRange -> ">${fmt(overV, 0)}V*"
            else -> "${fmt(s.provisionalVeqv, 1)}V*"
        }
        val sensSub = when {
            sensNotRun -> "Not assessed"
            s.aboveDeviceRange -> "Missed max pulse"
            else -> "${fmt(s.isoDb, 0)} dB · ${fmt(s.thresholdGrms, 2)}g"
        }

        val rb = report.romberg
        val balColor = when {
            rb == null -> COL_FAINT
            rb.balanceStabilityPct < 60 || (rb.rombergRatio ?: 0f) >= 1.8f -> COL_CORAL
            rb.balanceStabilityPct < 80 -> COL_AMBER
            else -> COL_EMERALD
        }
        val balFrac = rb?.let { it.balanceStabilityPct / 100f } ?: 0f
        val balVal = rb?.let { "${it.balanceStabilityPct}%" } ?: "Skip"
        val balSub = rb?.rombergRatio?.let { "EO/EC ${fmt(it, 2)}×" } ?: if (rb != null) "EC-only" else "Not run"

        val honColor = when {
            s.catchHonestyPct >= 85 -> COL_EMERALD
            s.catchHonestyPct >= 70 -> COL_AMBER
            else -> COL_CORAL
        }
        val honFrac = s.catchHonestyPct / 100f
        val honVal = "${s.catchHonestyPct}%"
        val honSub = "${s.shamTotal - s.shamFalsePositives}/${s.shamTotal} sham passed"

        val slotW = ringCardW / 3f
        val ringCy = y + 92f
        val ringR = 45f
        drawVectorRing(c, MARGIN_X + slotW * 0.5f, ringCy, ringR, sensFrac, sensColor, sensVal, "Sensitivity", sensSub, sans, medium, bold)
        drawVectorRing(c, MARGIN_X + slotW * 1.5f, ringCy, ringR, balFrac, balColor, balVal, "Balance", balSub, sans, medium, bold)
        drawVectorRing(c, MARGIN_X + slotW * 2.5f, ringCy, ringR, honFrac, honColor, honVal, "Catch Honesty", honSub, sans, medium, bold)

        // Vertical faint dividers between rings
        val divP = strokePaint(COL_HAIRLINE, 1f)
        c.drawLine(MARGIN_X + slotW, y + 48f, MARGIN_X + slotW, y + h - 22f, divP)
        c.drawLine(MARGIN_X + slotW * 2f, y + 48f, MARGIN_X + slotW * 2f, y + h - 22f, divP)

        // Right: MDRF IDRS Diabetes Risk Questionnaire Gauge Card
        val rx = MARGIN_X + ringCardW + gap
        drawCard(c, rx, y, idrsCardW, h, COL_SURFACE, COL_CARD_BORDER, 16f)
        val idrsColor = when (report.idrsBand) {
            IdrsBand.LOW -> COL_EMERALD
            IdrsBand.MODERATE -> COL_AMBER
            IdrsBand.HIGH -> COL_CORAL
        }
        c.drawText(
            "MDRF IDRS SCORE",
            rx + 22f,
            y + 26f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )
        drawPill(
            c,
            rx + idrsCardW - 98f,
            y + 12f,
            report.idrsBand.name,
            idrsColor,
            tintWithAlpha(idrsColor, 26),
            bold,
            10.5f,
            minW = 76f
        )

        val scoreP = paint(COL_INK, 44f, bold)
        c.drawText("${report.idrsScore}", rx + 22f, y + 84f, scoreP)
        c.drawText("/ 100", rx + 26f + scoreP.measureText("${report.idrsScore}"), y + 84f, paint(COL_MUTED, 18f, medium))

        // Segmented risk bar (0-30 low, 30-60 mod, 60-100 high)
        val bx = rx + 22f
        val bw = idrsCardW - 44f
        val by = y + 106f
        val bh = 10f
        val gapB = 4f
        val w1 = bw * 0.29f - gapB / 2f
        val w2 = bw * 0.30f - gapB
        val w3 = bw - w1 - w2 - gapB * 2f
        c.drawRoundRect(RectF(bx, by, bx + w1, by + bh), 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(COL_EMERALD, 180) })
        c.drawRoundRect(RectF(bx + w1 + gapB, by, bx + w1 + gapB + w2, by + bh), 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(COL_AMBER, 190) })
        c.drawRoundRect(RectF(bx + w1 + gapB + w2 + gapB, by, bx + bw, by + bh), 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(COL_CORAL, 200) })

        val pinX = bx + (report.idrsScore.coerceIn(0, 100) / 100f) * bw
        c.drawCircle(pinX, by + bh / 2f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        c.drawCircle(pinX, by + bh / 2f, 9f, strokePaint(COL_INK, 2.5f))
        c.drawCircle(pinX, by + bh / 2f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = idrsColor })

        c.drawText("0", bx, by + 26f, paint(COL_FAINT, 10.5f, sans))
        c.drawText("30", bx + bw * 0.29f, by + 26f, paint(COL_FAINT, 10.5f, sans).apply { textAlign = Paint.Align.CENTER })
        c.drawText("60 HIGH", bx + bw * 0.60f, by + 26f, paint(COL_FAINT, 10.5f, sans).apply { textAlign = Paint.Align.CENTER })
        c.drawText("100", bx + bw, by + 26f, paint(COL_FAINT, 10.5f, sans).apply { textAlign = Paint.Align.RIGHT })

        drawMultiline(
            c,
            "Screening questionnaire only — a blood test (HbA1c / FPG) is required to diagnose diabetes.",
            bx,
            y + 144f,
            (idrsCardW - 44f).toInt(),
            11.5f,
            COL_SLATE,
            sans,
            maxLines = 2
        )
    }

    /** Two-column clinical biophysics & intake detail cards. */
    private fun drawBiophysicsGrid(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val y = 502f
        val h = 230f
        val gap = 16f
        val colW = (CONTENT_W - gap) / 2f

        // Left: Vibrotactile Biophysics + Spectrum Bar
        drawCard(c, MARGIN_X, y, colW, h, COL_SURFACE, COL_CARD_BORDER, 16f)
        val s = report.sensory
        c.drawText(
            "VIBROTACTILE BIOPHYSICS",
            MARGIN_X + 20f,
            y + 26f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )
        drawPill(
            c,
            MARGIN_X + colW - 116f,
            y + 12f,
            s.reliabilityGrade.name.replace("_", " ").take(10),
            if (s.reliabilityGrade == ReliabilityGrade.RELIABLE) COL_EMERALD else COL_AMBER,
            tintWithAlpha(if (s.reliabilityGrade == ReliabilityGrade.RELIABLE) COL_EMERALD else COL_AMBER, 24),
            bold,
            10f,
            minW = 96f
        )

        // Spectrum scale 0..40 V-eqv*
        val sx = MARGIN_X + 20f
        val sw = colW - 40f
        val sy = y + 46f
        val sh = 8f
        val seg1 = sw * (15f / 40f) - 2f
        val seg2 = sw * (10f / 40f) - 4f
        val seg3 = sw - seg1 - seg2 - 6f
        c.drawRoundRect(RectF(sx, sy, sx + seg1, sy + sh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_EMERALD })
        c.drawRoundRect(RectF(sx + seg1 + 3f, sy, sx + seg1 + 3f + seg2, sy + sh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_AMBER })
        c.drawRoundRect(RectF(sx + seg1 + 6f + seg2, sy, sx + sw, sy + sh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_CORAL })
        if (s.reliabilityGrade != ReliabilityGrade.INCOMPLETE) {
            val vMark = if (s.aboveDeviceRange) s.deviceMaxVeqv else s.provisionalVeqv
            val mx = sx + (vMark.coerceIn(0f, 40f) / 40f) * sw
            c.drawCircle(mx, sy + sh / 2f, 7.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            c.drawCircle(mx, sy + sh / 2f, 7.5f, strokePaint(COL_INK, 2.2f))
        }
        c.drawText("0", sx, sy + 22f, paint(COL_FAINT, 10f, sans))
        c.drawText("15V* borderline", sx + sw * 0.375f, sy + 22f, paint(COL_FAINT, 10f, sans).apply { textAlign = Paint.Align.CENTER })
        c.drawText("25V* high", sx + sw * 0.65f, sy + 22f, paint(COL_FAINT, 10f, sans).apply { textAlign = Paint.Align.CENTER })
        c.drawText("40+", sx + sw, sy + 22f, paint(COL_FAINT, 10f, sans).apply { textAlign = Paint.Align.RIGHT })

        val estTag = if (s.fEstIsMeasured) "" else " est."
        val maskShort = if (s.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) "Earphone pink noise" else "Quiet room"
        val siteShort = s.site.name.replace("_", " ").lowercase(Locale.US).replaceFirstChar { it.uppercase() }
        val kvRowsLeft = listOf(
            "Raw threshold" to "${fmt(s.thresholdGrms, 4)} g RMS · ${fmt(s.estimatedDisplacementUm, 2)} μm",
            "ISO level & freq" to "${fmt(s.isoDb, 1)} dB · ${fmt(s.fEstHz, 0)} Hz$estTag",
            "95% credible int." to "[${fmt(s.ci95LowVeqv, 1)}, ${fmt(s.ci95HighVeqv, 1)}] V-eqv*",
            "Site & masking" to "$siteShort · $maskShort"
        )
        drawKvTable(c, sx, y + 86f, sw, kvRowsLeft, sans, medium)

        drawMultiline(
            c,
            "Provisional V-eqv* index is unvalidated pending clinical biothesiometer study; raw physical units shown above.",
            sx,
            y + 194f,
            sw.toInt(),
            10.5f,
            COL_MUTED,
            sans,
            maxLines = 2
        )

        // Right: Romberg Postural Sway + DNS / IWGDF Intake
        val rx = MARGIN_X + colW + gap
        drawCard(c, rx, y, colW, h, COL_SURFACE, COL_CARD_BORDER, 16f)
        c.drawText(
            "POSTURAL SWAY & INTAKE",
            rx + 20f,
            y + 26f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )
        val rix = rx + 20f
        val riw = colW - 40f
        val rb = report.romberg
        if (rb != null) {
            val eoText = rb.eyesOpen?.let {
                "A95 ${fmt(it.ellipseArea95Deg2, 2)} deg² · RMS ${fmt(it.rmsSwayDeg, 2)}° · ${it.balanceStabilityPct}%"
            } ?: "Not captured (EC-only)"
            val ecText = "A95 ${fmt(rb.ellipseArea95Deg2, 2)} deg² · RMS ${fmt(rb.rmsSwayDeg, 2)}° · ${fmt(rb.pathVelocityDegPerSec, 2)}°/s"
            drawKvTable(
                c, rix, y + 48f, riw,
                listOf(
                    "Eyes-Open (EO)" to eoText,
                    "Eyes-Closed (EC)" to ecText
                ),
                sans, medium
            )

            // Stacked horizontal frequency band bar
            val fby = y + 106f
            val fbh = 10f
            val visFrac = (rb.psdVisualPct / 100f).coerceIn(0f, 1f)
            val propFrac = (rb.psdProprioceptivePct / 100f).coerceIn(0f, 1f)
            val tremFrac = (1f - visFrac - propFrac).coerceAtLeast(0f)
            val wVis = riw * visFrac
            val wProp = riw * propFrac
            val wTrem = (riw - wVis - wProp).coerceAtLeast(0f)
            c.drawRoundRect(RectF(rix, fby, rix + wVis - 1.5f, fby + fbh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_SAPPHIRE })
            c.drawRoundRect(RectF(rix + wVis + 1.5f, fby, rix + wVis + wProp - 1.5f, fby + fbh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_INDIGO })
            c.drawRoundRect(RectF(rix + wVis + wProp + 1.5f, fby, rix + wVis + wProp + wTrem, fby + fbh), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_AMBER })

            c.drawText(
                "Vis ${fmt(rb.psdVisualPct, 0)}%  ·  Prop ${fmt(rb.psdProprioceptivePct, 0)}%  ·  Trem ${fmt(rb.psdTremorPct, 0)}%",
                rix,
                fby + 25f,
                paint(COL_SLATE, 11f, medium)
            )
        } else {
            c.drawText("Romberg balance step was skipped for this session.", rix, y + 72f, paint(COL_MUTED, 14f, sans))
        }

        // Divider + DNS & Foot History summary
        c.drawLine(rix, y + 144f, rix + riw, y + 144f, strokePaint(COL_HAIRLINE, 1f))
        val activeDns = DnsSymptomChecker.activeLabelsEn(report.dnsSymptoms)
        c.drawText(
            "DNS 4-Check:",
            rix,
            y + 168f,
            paint(COL_SLATE, 12.5f, bold)
        )
        c.drawText(
            if (activeDns.isEmpty()) "None reported" else activeDns.joinToString(" · "),
            rix + 96f,
            y + 168f,
            paint(if (activeDns.isEmpty()) COL_EMERALD else COL_CORAL, 12.5f, bold)
        )
        val histItems = buildList {
            if (profile.hasKnownPadOrClaudication) add("PAD")
            if (profile.hasVisibleFootDeformity) add("Deformity")
            if (profile.hasPriorUlcerOrAmputation) add("Prior ulcer")
            if (profile.hasEndStageRenalDisease) add("ESRD")
        }
        c.drawText(
            "IWGDF History: ${if (histItems.isEmpty()) "None checked" else histItems.joinToString(" · ")}",
            rix,
            y + 194f,
            paint(COL_SLATE, 12f, sans)
        )
    }

    /** High-impact 6-month CI whisker trend chart + Polar EO/EC Romberg sway radar. */
    private fun drawVisualsRow(
        c: Canvas,
        report: ScreeningReport,
        trend: List<TrendPoint>,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val y = 748f
        val h = 330f
        val gap = 16f
        val trendW = 736f
        val swayW = CONTENT_W - trendW - gap

        // 5a. 6-Month Trend Card
        drawCard(c, MARGIN_X, y, trendW, h, Color.WHITE, COL_CARD_BORDER, 16f)
        c.drawText(
            "6-MONTH SENSITIVITY TREND (V-EQV*)",
            MARGIN_X + 20f,
            y + 28f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )

        val points = if (trend.isNotEmpty()) trend else listOf(
            TrendPoint(
                report.timestampMs,
                report.sensory.provisionalVeqv,
                report.sensory.ci95LowVeqv,
                report.sensory.ci95HighVeqv,
                report.sensory.reliabilityGrade,
                report.isSampleRecord
            )
        )
        val sortedPts = points.sortedBy { it.timestampMs }
        if (sortedPts.size >= 2) {
            val delta = sortedPts.last().provisionalVeqv - sortedPts.first().provisionalVeqv
            val dCol = if (delta >= 2.0f) COL_AMBER else COL_EMERALD
            val label = String.format(Locale.US, "%+.1f V* across %d visits", delta, sortedPts.size)
            drawPill(c, MARGIN_X + trendW - 196f, y + 12f, label, dCol, tintWithAlpha(dCol, 24), bold, 11f, minW = 176f)
        } else if (report.isSampleRecord) {
            drawPill(c, MARGIN_X + trendW - 140f, y + 12f, "SAMPLE DATA", COL_AMBER, tintWithAlpha(COL_AMBER, 24), bold, 10.5f, minW = 120f)
        }

        val pLeft = MARGIN_X + 54f
        val pTop = y + 54f
        val pRight = MARGIN_X + trendW - 28f
        val pBottom = y + h - 46f
        val pH = pBottom - pTop
        val yMax = maxOf(34f, (sortedPts.maxOf { it.ci95HighVeqv } + 5f)).coerceAtMost(50f)
        fun yForV(v: Float): Float = pBottom - (v.coerceIn(0f, yMax) / yMax) * pH

        // Whisper-soft horizontal clinical threshold bands
        c.drawRect(pLeft, yForV(yMax), pRight, yForV(minOf(25f, yMax)), Paint().apply { color = tintWithAlpha(COL_CORAL, 11) })
        if (yMax > 15f) {
            c.drawRect(pLeft, yForV(minOf(25f, yMax)), pRight, yForV(15f), Paint().apply { color = tintWithAlpha(COL_AMBER, 13) })
        }
        c.drawRect(pLeft, yForV(minOf(15f, yMax)), pRight, yForV(0f), Paint().apply { color = tintWithAlpha(COL_EMERALD, 12) })

        val dashGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COL_HAIRLINE; style = Paint.Style.STROKE; strokeWidth = 1.2f
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        val lblP = paint(COL_MUTED, 11f, sans).apply { textAlign = Paint.Align.RIGHT }
        for (tick in listOf(0f, 15f, 25f, 35f).filter { it <= yMax }) {
            val ty = yForV(tick)
            if (tick == 15f) {
                val warnP = Paint(dashGrid).apply { color = tintWithAlpha(COL_AMBER, 120) }
                c.drawLine(pLeft, ty, pRight, ty, warnP)
            } else if (tick == 25f) {
                val hiP = Paint(dashGrid).apply { color = tintWithAlpha(COL_CORAL, 120) }
                c.drawLine(pLeft, ty, pRight, ty, hiP)
            } else {
                c.drawLine(pLeft, ty, pRight, ty, if (tick == 0f) strokePaint(COL_CARD_BORDER, 1.5f) else dashGrid)
            }
            c.drawText("${tick.toInt()}", pLeft - 10f, ty + 4f, lblP)
        }

        val tMin = sortedPts.first().timestampMs
        val tMax = sortedPts.last().timestampMs.coerceAtLeast(tMin + 1L)
        val dateFmt = SimpleDateFormat("dd MMM", Locale.US)

        val coords = sortedPts.mapIndexed { idx, pt ->
            val frac = if (sortedPts.size == 1) 0.5f else (pt.timestampMs - tMin).toFloat() / (tMax - tMin).toFloat()
            val px = pLeft + 34f + frac * (pRight - pLeft - 68f)
            val py = yForV(pt.provisionalVeqv)
            Pair(px, py) to pt
        }

        // Smooth cubic curve + gradient area fill under curve
        if (coords.size > 1) {
            val curve = Path()
            val area = Path()
            coords.forEachIndexed { idx, (xy, _) ->
                if (idx == 0) {
                    curve.moveTo(xy.first, xy.second)
                    area.moveTo(xy.first, pBottom)
                    area.lineTo(xy.first, xy.second)
                } else {
                    val prev = coords[idx - 1].first
                    val midX = (prev.first + xy.first) / 2f
                    curve.cubicTo(midX, prev.second, midX, xy.second, xy.first, xy.second)
                    area.cubicTo(midX, prev.second, midX, xy.second, xy.first, xy.second)
                }
            }
            area.lineTo(coords.last().first.first, pBottom)
            area.close()
            c.drawPath(
                area,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, pTop, 0f, pBottom,
                        intArrayOf(tintWithAlpha(COL_SAPPHIRE, 52), tintWithAlpha(COL_SAPPHIRE, 4)),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
            )
            c.drawPath(
                curve,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COL_OBSIDIAN; strokeWidth = 3f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
                }
            )
        }

        // 95% CI whiskers, end-caps, value callouts & X-axis date ticks
        val whiskerP = strokePaint(tintWithAlpha(COL_SLATE, 130), 1.8f)
        val dateP = paint(COL_MUTED, 10.5f, sans).apply { textAlign = Paint.Align.CENTER }
        val valP = paint(COL_INK, 11.5f, bold).apply { textAlign = Paint.Align.CENTER }
        coords.forEachIndexed { idx, (xy, pt) ->
            val (px, py) = xy
            val yLo = yForV(pt.ci95LowVeqv)
            val yHi = yForV(pt.ci95HighVeqv)
            c.drawLine(px, yLo, px, yHi, whiskerP)
            c.drawLine(px - 5f, yLo, px + 5f, yLo, whiskerP)
            c.drawLine(px - 5f, yHi, px + 5f, yHi, whiskerP)

            val dotCol = when {
                pt.provisionalVeqv >= 25f -> COL_CORAL
                pt.provisionalVeqv >= 15f -> COL_AMBER
                else -> COL_EMERALD
            }
            val isLast = idx == coords.lastIndex
            if (isLast) {
                c.drawCircle(px, py, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(dotCol, 42) })
            }
            c.drawCircle(px, py, if (isLast) 7f else 5.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            c.drawCircle(px, py, if (isLast) 5f else 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotCol })

            // Value above whisker
            val labelY = (yHi - 8f).coerceAtLeast(pTop + 10f)
            c.drawText(fmt(pt.provisionalVeqv, 1), px, labelY, valP)

            // X-axis date tick
            if (coords.size <= 6 || idx == 0 || idx == coords.lastIndex || idx == coords.size / 2) {
                c.drawText(dateFmt.format(Date(pt.timestampMs)), px, pBottom + 20f, dateP)
            }
        }
        c.drawText(
            "Shaded bands: <15 normal · 15–25 borderline · 25+ elevated (bars = 95% credible interval)",
            pLeft,
            y + h - 10f,
            paint(COL_FAINT, 10f, sans)
        )

        // 5b. Polar EO/EC Romberg Sway Radar Card
        val rx = MARGIN_X + trendW + gap
        drawCard(c, rx, y, swayW, h, Color.WHITE, COL_CARD_BORDER, 16f)
        c.drawText(
            "ROMBERG SWAY (±5°)",
            rx + 20f,
            y + 28f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.12f }
        )
        val cx = rx + swayW / 2f
        val cy = y + 168f
        val rad = 104f
        c.drawCircle(cx, cy, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_SURFACE })
        c.drawCircle(cx, cy, rad, strokePaint(COL_CARD_BORDER, 1.4f))
        c.drawCircle(cx, cy, rad * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COL_CARD_BORDER; style = Paint.Style.STROKE; strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
        })
        c.drawLine(cx - rad, cy, cx + rad, cy, strokePaint(COL_HAIRLINE, 1.2f))
        c.drawLine(cx, cy - rad, cx, cy + rad, strokePaint(COL_HAIRLINE, 1.2f))

        c.drawText("AP", cx + 4f, cy - rad + 15f, paint(COL_FAINT, 9.5f, bold))
        c.drawText("ML", cx + rad - 22f, cy - 5f, paint(COL_FAINT, 9.5f, bold))
        c.drawText("2.5°", cx + 4f, cy - rad * 0.5f + 12f, paint(COL_FAINT, 9f, sans))

        report.romberg?.let { rb ->
            val pxPerDeg = rad / 5f
            rb.eyesOpen?.let { eo ->
                val eoRx = (eo.semiMajorDeg * pxPerDeg).coerceIn(5f, rad)
                val eoRy = (eo.semiMinorDeg * pxPerDeg).coerceIn(4f, rad)
                val eoDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COL_EMERALD; style = Paint.Style.STROKE; strokeWidth = 2.2f
                    pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
                }
                c.save()
                c.rotate(eo.ellipseAngleDeg, cx, cy)
                c.drawOval(RectF(cx - eoRx, cy - eoRy, cx + eoRx, cy + eoRy), eoDash)
                c.restore()
            }
            val ecRx = (rb.semiMajorDeg * pxPerDeg).coerceIn(6f, rad)
            val ecRy = (rb.semiMinorDeg * pxPerDeg).coerceIn(5f, rad)
            c.save()
            c.rotate(rb.ellipseAngleDeg, cx, cy)
            val oval = RectF(cx - ecRx, cy - ecRy, cx + ecRx, cy + ecRy)
            c.drawOval(oval, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(COL_SAPPHIRE, 54) })
            c.drawOval(oval, strokePaint(COL_SAPPHIRE, 2.8f))
            c.restore()

            c.drawCircle(cx, cy, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_OBSIDIAN })

            // Clean bottom legend dots
            val ly = y + h - 22f
            c.drawCircle(rx + 26f, ly - 4f, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_EMERALD })
            c.drawText("EO baseline", rx + 36f, ly, paint(COL_SLATE, 11f, medium))
            c.drawCircle(rx + 148f, ly - 4f, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_SAPPHIRE })
            c.drawText("EC 95% ellipse", rx + 158f, ly, paint(COL_SLATE, 11f, medium))
        } ?: run {
            c.drawText("Skipped", cx, cy + 5f, paint(COL_MUTED, 14f, medium).apply { textAlign = Paint.Align.CENTER })
        }
    }

    /** Crisp left-accent safety & referral flag bar. */
    private fun drawFlagsStrip(
        c: Canvas,
        report: ScreeningReport,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val y = 1094f
        val h = 88f
        val hasFlags = report.discordanceFlags.isNotEmpty()
        val accent = if (hasFlags) COL_AMBER else COL_EMERALD
        val fill = if (hasFlags) tintWithAlpha(COL_AMBER, 16) else tintWithAlpha(COL_EMERALD, 14)

        drawCard(c, MARGIN_X, y, CONTENT_W, h, fill, tintWithAlpha(accent, 90), 14f)
        // Bold left accent bar
        c.drawRoundRect(
            RectF(MARGIN_X, y, MARGIN_X + 7f, y + h),
            4f, 4f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        )

        c.drawText(
            if (hasFlags) "CLINICAL REVIEW & REFERRAL FLAGS (${report.discordanceFlags.size})" else "CLINICAL REVIEW STATUS",
            MARGIN_X + 24f,
            y + 26f,
            paint(accent, 11f, bold).apply { letterSpacing = 0.11f }
        )
        if (!hasFlags) {
            c.drawText(
                "No discordant safety flags detected. Continue routine annual screening and daily foot inspection.",
                MARGIN_X + 24f,
                y + 56f,
                paint(COL_INK, 14.5f, medium)
            )
            return
        }
        val shown = report.discordanceFlags.take(4)
        if (shown.size == 1) {
            drawMultiline(
                c,
                ClinicalFusion.flagTextEn(shown[0]),
                MARGIN_X + 24f,
                y + 37f,
                (CONTENT_W - 48f).toInt(),
                14f,
                COL_INK,
                medium,
                maxLines = 2
            )
        } else {
            shown.forEachIndexed { idx, flag ->
                val col = idx % 2
                val row = idx / 2
                val fx = MARGIN_X + 24f + col * 540f
                val fy = y + 36f + row * 24f
                drawMultiline(c, "• ${ClinicalFusion.flagTextEn(flag)}", fx, fy, 520, 12f, COL_INK, sans, maxLines = 1)
            }
        }
    }

    /** Side-by-side bilingual English + Hindi Devanagari care checklist. */
    private fun drawCarePlansRow(
        c: Canvas,
        report: ScreeningReport,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface,
        devanagari: Typeface
    ) {
        val y = 1198f
        val h = 218f
        val gap = 16f
        val colW = (CONTENT_W - gap) / 2f
        val srcLabel = if (report.carePlanSource == "GEMMA_3N_E2B") "Gemma 3n E2B" else "Verified Template"

        // English column
        drawCard(c, MARGIN_X, y, colW, h, COL_SURFACE, COL_CARD_BORDER, 16f)
        c.drawRoundRect(
            RectF(MARGIN_X + 20f, y, MARGIN_X + 112f, y + 4f),
            2f, 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_ROYAL }
        )
        c.drawText("Patient Care Plan — English", MARGIN_X + 20f, y + 30f, paint(COL_INK, 15.5f, bold))
        drawPill(c, MARGIN_X + colW - 144f, y + 14f, srcLabel, COL_ROYAL, tintWithAlpha(COL_ROYAL, 20), bold, 10f, minW = 124f)
        drawMultiline(c, report.carePlanEn, MARGIN_X + 20f, y + 46f, (colW - 40f).toInt(), 14f, COL_INK, sans, maxLines = 9)

        // Hindi Devanagari column (positioned cleanly inside x: 625..1167, y: 938..1500 for test coverage)
        val rx = MARGIN_X + colW + gap
        drawCard(c, rx, y, colW, h, COL_SURFACE, COL_CARD_BORDER, 16f)
        c.drawRoundRect(
            RectF(rx + 20f, y, rx + 112f, y + 4f),
            2f, 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_EMERALD }
        )
        c.drawText("देखभाल योजना — हिंदी", rx + 20f, y + 30f, paint(COL_INK, 16f, devanagari))
        drawPill(c, rx + colW - 144f, y + 14f, srcLabel, COL_EMERALD, tintWithAlpha(COL_EMERALD, 22), bold, 10f, minW = 124f)
        drawMultiline(c, report.carePlanHi, rx + 20f, y + 46f, (colW - 40f).toInt(), 15f, COL_INK, devanagari, maxLines = 9)
    }

    /** Offline FHIR R4 QR code, SHA-256 tamper-evident vault card & OPD clinician sign-off line. */
    private fun drawVerificationFooter(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface,
        mono: Typeface
    ) {
        val y = 1434f
        val h = 252f
        val qrBoxW = 252f

        // Framed QR container
        drawCard(c, MARGIN_X, y, qrBoxW, h, Color.WHITE, COL_CARD_BORDER, 16f)
        val gender = if (profile.sex == "F") "female" else "male"
        val qrRes = qr.encodeReport(report, gender)
        if (qrRes is Outcome.Ok) {
            val bmp = qr.renderBitmap(qrRes.value.matrix, 300)
            val sharpPaint = Paint().apply { isFilterBitmap = false }
            c.drawBitmap(bmp, null, RectF(MARGIN_X + 18f, y + 16f, MARGIN_X + qrBoxW - 18f, y + qrBoxW - 20f), sharpPaint)
            bmp.recycle()
        } else {
            c.drawText("QR unavailable", MARGIN_X + qrBoxW / 2f, y + h / 2f, paint(COL_MUTED, 14f, sans).apply { textAlign = Paint.Align.CENTER })
        }
        c.drawText(
            "SPARSH1 · FHIR R4 QR",
            MARGIN_X + qrBoxW / 2f,
            y + h - 10f,
            paint(COL_MUTED, 10f, bold).apply { textAlign = Paint.Align.CENTER; letterSpacing = 0.08f }
        )

        // Integrity & Sign-Off Card
        val vx = MARGIN_X + qrBoxW + 16f
        val vw = CONTENT_W - qrBoxW - 16f
        drawCard(c, vx, y, vw, h, COL_SURFACE, COL_CARD_BORDER, 16f)

        c.drawText(
            "CRYPTOGRAPHIC INTEGRITY & OFFLINE PRIVACY PROOF",
            vx + 22f,
            y + 28f,
            paint(COL_MUTED, 11f, bold).apply { letterSpacing = 0.11f }
        )
        // Monospace SHA-256 pill box
        val hashRect = RectF(vx + 22f, y + 40f, vx + vw - 22f, y + 98f)
        c.drawRoundRect(hashRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        c.drawRoundRect(hashRect, 10f, 10f, strokePaint(COL_HAIRLINE, 1f))
        val hash = report.sha256Checksum
        c.drawText("SHA-256", vx + 36f, y + 58f, paint(COL_MUTED, 9.5f, bold))
        c.drawText(hash.take(32), vx + 36f, y + 76f, paint(COL_OBSIDIAN, 15.5f, mono))
        c.drawText(hash.drop(32), vx + 36f, y + 93f, paint(COL_OBSIDIAN, 15.5f, mono))

        // Three compact trust chips
        val chipY = y + 114f
        drawPill(c, vx + 22f, chipY, "0 B Cloud Egress", COL_EMERALD, tintWithAlpha(COL_EMERALD, 22), bold, 10.5f)
        drawPill(c, vx + 178f, chipY, "No INTERNET Perm", COL_ROYAL, tintWithAlpha(COL_ROYAL, 20), bold, 10.5f)
        drawPill(c, vx + 344f, chipY, "Base45 + zlib QR", COL_INDIGO, tintWithAlpha(COL_INDIGO, 20), bold, 10.5f)

        c.drawText(
            "Scan QR with any offline FHIR R4 reader to verify exact payload hash. Blood tests diagnose diabetes; confirm elevated flags clinically.",
            vx + 22f,
            y + 162f,
            paint(COL_SLATE, 11.5f, sans)
        )

        // Blank printable clinician sign-off strip
        c.drawLine(vx + 22f, y + 184f, vx + vw - 22f, y + 184f, strokePaint(COL_HAIRLINE, 1f))
        c.drawText("Clinician Notes & Signature", vx + 22f, y + 206f, paint(COL_MUTED, 10.5f, bold))
        c.drawLine(vx + 22f, y + 234f, vx + 490f, y + 234f, strokePaint(COL_CARD_BORDER, 1.2f))
        c.drawText("Date", vx + 520f, y + 206f, paint(COL_MUTED, 10.5f, bold))
        c.drawLine(vx + 520f, y + 234f, vx + vw - 22f, y + 234f, strokePaint(COL_CARD_BORDER, 1.2f))
    }

    private fun drawPageFooter(c: Canvas, sans: Typeface, medium: Typeface) {
        c.drawLine(MARGIN_X, 1704f, RIGHT_X, 1704f, strokePaint(COL_HAIRLINE, 1f))
        c.drawText(
            "Generated offline by Sparsh 2.0  ·  Preventive screening summary (not a clinical diagnosis)",
            MARGIN_X,
            1730f,
            paint(COL_MUTED, 12f, sans)
        )
        c.drawText(
            "Page 1 of 1",
            RIGHT_X,
            1730f,
            paint(COL_SLATE, 12f, medium).apply { textAlign = Paint.Align.RIGHT }
        )
    }

    private fun drawSampleWatermark(c: Canvas, bold: Typeface) {
        c.save()
        c.translate(GRID_W / 2f, GRID_H / 2f)
        c.rotate(-28f)
        val wm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintWithAlpha(COL_AMBER, 16)
            typeface = bold
            textSize = 112f
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("SAMPLE HISTORY", 0f, 36f, wm)
        c.restore()
    }

    /** Exact geometric reproduction of Sparsh's damped-wave brand emblem in vector PDF primitives. */
    private fun drawSparshBrandMark(c: Canvas, x: Float, y: Float, size: Float) {
        val r = RectF(x, y, x + size, y + size)
        c.drawRoundRect(r, size * 0.24f, size * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F1D33")
        })
        c.drawRoundRect(r, size * 0.24f, size * 0.24f, strokePaint(tintWithAlpha(Color.WHITE, 46), 1.4f))

        val cx = x + size / 2f
        val cy = y + size / 2f
        val arcR = size * 0.36f
        val arcOval = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintWithAlpha(Color.WHITE, 120)
            style = Paint.Style.STROKE
            strokeWidth = size * 0.045f
            strokeCap = Paint.Cap.ROUND
        }
        c.drawArc(arcOval, 142f, 76f, false, arcP)
        c.drawArc(arcOval, -38f, 76f, false, arcP)

        val wave = Path().apply {
            moveTo(cx - size * 0.30f, cy)
            cubicTo(cx - size * 0.20f, cy, cx - size * 0.17f, cy - size * 0.18f, cx - size * 0.10f, cy - size * 0.18f)
            cubicTo(cx - size * 0.04f, cy - size * 0.18f, cx - size * 0.02f, cy + size * 0.23f, cx + size * 0.03f, cy + size * 0.23f)
            cubicTo(cx + size * 0.09f, cy + size * 0.23f, cx + size * 0.11f, cy - size * 0.14f, cx + size * 0.17f, cy - size * 0.14f)
            cubicTo(cx + size * 0.22f, cy - size * 0.14f, cx + size * 0.24f, cy, cx + size * 0.30f, cy)
        }
        c.drawPath(
            wave,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = size * 0.075f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        )
        c.drawCircle(cx + size * 0.26f, cy - size * 0.26f, size * 0.068f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COL_EMERALD_BRIGHT
        })
    }

    private fun drawVectorRing(
        c: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        color: Int,
        valueText: String,
        title: String,
        subText: String,
        sans: Typeface,
        medium: Typeface,
        bold: Typeface
    ) {
        val sw = 10f
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        c.drawArc(oval, 0f, 360f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = COL_SURFACE_ALT; style = Paint.Style.STROKE; strokeWidth = sw
        })
        if (progress > 0.01f) {
            c.drawArc(oval, -90f, 360f * progress.coerceIn(0f, 1f), false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND
            })
        }
        c.drawText(
            valueText,
            cx,
            cy + 8f,
            paint(COL_INK, if (valueText.length > 5) 18f else 21f, bold).apply { textAlign = Paint.Align.CENTER }
        )
        c.drawText(
            title,
            cx,
            cy + radius + 24f,
            paint(COL_INK, 14f, bold).apply { textAlign = Paint.Align.CENTER }
        )
        c.drawText(
            subText,
            cx,
            cy + radius + 42f,
            paint(COL_MUTED, 11.5f, sans).apply { textAlign = Paint.Align.CENTER }
        )
    }

    private fun drawKvTable(
        c: Canvas,
        x: Float,
        startY: Float,
        width: Float,
        rows: List<Pair<String, String>>,
        sans: Typeface,
        medium: Typeface
    ) {
        val rowH = 25f
        rows.forEachIndexed { idx, (k, v) ->
            val ry = startY + idx * rowH + 14f
            c.drawText(k, x, ry, paint(COL_MUTED, 12f, sans))
            c.drawText(v, x + width, ry, paint(COL_INK, 12f, medium).apply { textAlign = Paint.Align.RIGHT })
            if (idx < rows.lastIndex) {
                val divY = startY + (idx + 1) * rowH
                c.drawLine(x, divY, x + width, divY, strokePaint(COL_HAIRLINE, 0.8f))
            }
        }
    }

    private fun drawPill(
        c: Canvas,
        x: Float,
        y: Float,
        text: String,
        fg: Int,
        bg: Int,
        bold: Typeface,
        textSize: Float,
        minW: Float = 0f
    ) {
        val tp = paint(fg, textSize, bold).apply { letterSpacing = 0.04f }
        val w = maxOf(minW, tp.measureText(text) + 22f)
        val h = textSize + 13f
        c.drawRoundRect(RectF(x, y, x + w, y + h), h / 2f, h / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        tp.textAlign = Paint.Align.CENTER
        c.drawText(text, x + w / 2f, y + h / 2f + textSize * 0.35f, tp)
    }

    private fun drawCard(c: Canvas, x: Float, y: Float, w: Float, h: Float, fill: Int, stroke: Int, radius: Float) {
        val r = RectF(x, y, x + w, y + h)
        c.drawRoundRect(r, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        c.drawRoundRect(r, radius, radius, strokePaint(stroke, 1.15f))
    }

    private fun drawMultiline(
        c: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Int,
        size: Float,
        color: Int,
        tf: Typeface,
        maxLines: Int
    ) {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = size
            this.typeface = tf
        }
        val sl = StaticLayout.Builder.obtain(text, 0, text.length, tp, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(3f, 1.18f)
            .setMaxLines(maxLines)
            .build()
        c.save()
        c.translate(x, y)
        sl.draw(c)
        c.restore()
    }

    private fun strokePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = Paint.Style.STROKE
        this.strokeWidth = width
    }

    private fun paint(color: Int, size: Float, tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = size
        this.typeface = tf
    }

    private fun tintWithAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun fmt(v: Float, decimals: Int): String = "%.${decimals}f".format(Locale.US, v)

    private fun tierTitle(tier: IwgdfScreeningTier): String = when (tier) {
        IwgdfScreeningTier.TIER_0_VERY_LOW -> "Tier 0 · Very Low Risk"
        IwgdfScreeningTier.TIER_1_LOW -> "Tier 1 · Low Risk"
        IwgdfScreeningTier.TIER_2_MODERATE -> "Tier 2 · Moderate Risk"
        IwgdfScreeningTier.TIER_3_HIGH -> "Tier 3 · High Risk"
    }
}
