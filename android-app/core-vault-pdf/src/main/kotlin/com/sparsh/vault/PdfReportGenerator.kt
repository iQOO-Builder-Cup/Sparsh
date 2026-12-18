package com.sparsh.vault

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * FR-07 One-Page A4 Doctor PDF Generator.
 *
 * - PageInfo: 595 x 842 PostScript points; canvas scaled by 595f / 1240f so all regions align cleanly.
 * - Bundled Noto Sans Devanagari font rendered via StaticLayout for Hindi.
 * - Renders 3-ring screening metrics, ISO dB, raw g RMS / um, EO/EC Romberg Ratio, acoustic masking,
 *   active DNS symptoms, 6-month trend sparkline, deterministic flags, bilingual care plan, and SHA-256 FHIR QR.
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

        private val COL_TEXT = Color.parseColor("#0F172A")
        private val COL_SECONDARY = Color.parseColor("#475569")
        private val COL_EMERALD = Color.parseColor("#047857")
        private val COL_AMBER = Color.parseColor("#B45309")
        private val COL_CORAL = Color.parseColor("#B91C1C")
        private val COL_ACCENT = Color.parseColor("#0E7490")
        private val COL_BORDER = Color.parseColor("#CBD5E1")
        private val COL_CARD_BG = Color.parseColor("#F8FAFC")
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
        val latinSans = Typeface.SANS_SERIF
        val latinBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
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

            drawRegion1Header(canvas, report, profile, calibration, latinSans, latinBold)
            drawRegion2Disclaimer(canvas, latinBold)
            drawRegion3TierAndIdrs(canvas, report, latinSans, latinBold)
            drawRegion4AxesAndDns(canvas, report, profile, latinSans, latinBold)
            drawRegion5Visuals(canvas, report, trend, latinSans, latinBold)
            drawRegion6Flags(canvas, report, latinSans, latinBold)
            drawRegion7CarePlans(canvas, report, latinSans, latinBold, devanagariTypeface)
            drawRegion8Verification(canvas, report, profile, latinSans, latinBold, mono)
            drawRegion9Footer(canvas, latinSans)

            if (report.isSampleRecord || profile.isSampleDemoProfile) {
                drawSampleWatermark(canvas, latinBold)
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

    private fun drawRegion1Header(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        cal: CalibrationProfile?,
        sans: Typeface,
        bold: Typeface
    ) {
        val logoBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_ACCENT }
        c.drawRoundRect(RectF(60f, 50f, 156f, 146f), 20f, 20f, logoBg)
        val logoText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = bold
            textSize = 54f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("S", 108f, 118f, logoText)

        c.drawText("Sparsh — Screening Summary", 176f, 92f, paint(COL_TEXT, 34f, bold))
        c.drawText("Profile: ${profile.displayName} · ${profile.ageYears} y · ${profile.sex}", 176f, 128f, paint(COL_TEXT, 20f, sans))

        val rightPaint = paint(COL_TEXT, 20f, sans).apply { textAlign = Paint.Align.RIGHT }
        val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date(report.timestampMs))
        c.drawText(dateStr, 1180f, 92f, rightPaint)
        c.drawText("Session ${report.sessionId.take(8)}", 1180f, 128f, rightPaint)

        val devLine = if (cal != null) {
            "${cal.deviceModel} · API ${cal.androidApi} · IMU ${"%.0f".format(Locale.US, cal.imuActualHz)} Hz · " +
                "LRA ${cal.lraDriverMode.name} · DZ ${cal.deadzoneAmpMin} · Lat ${"%.0f".format(Locale.US, cal.actuatorLatencyMs)} ms"
        } else {
            "Calibration loaded from saved session record"
        }
        c.drawText(devLine, 60f, 164f, paint(COL_SECONDARY, 16f, sans))
    }

    private fun drawRegion2Disclaimer(c: Canvas, bold: Typeface) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_TEXT }
        c.drawRect(60f, 180f, 1180f, 226f, bg)
        val txt = paint(Color.WHITE, 22f, bold).apply { textAlign = Paint.Align.CENTER }
        c.drawText("SCREENING SUMMARY — NOT A CLINICAL DIAGNOSIS", 620f, 211f, txt)
    }

    private fun drawRegion3TierAndIdrs(c: Canvas, report: ScreeningReport, sans: Typeface, bold: Typeface) {
        val tierColor = when (report.iwgdfTier) {
            IwgdfScreeningTier.TIER_0_VERY_LOW -> COL_EMERALD
            IwgdfScreeningTier.TIER_1_LOW, IwgdfScreeningTier.TIER_2_MODERATE -> COL_AMBER
            IwgdfScreeningTier.TIER_3_HIGH -> COL_CORAL
        }
        drawCard(c, 60f, 240f, 550f, 120f, tintWithAlpha(tierColor, 24), tierColor)
        c.drawText("IWGDF-aligned screening tier", 78f, 266f, paint(COL_SECONDARY, 16f, sans))
        c.drawText(tierTitle(report.iwgdfTier), 78f, 302f, paint(tierColor, 28f, bold))
        val borderline = report.sensory.reliabilityGrade == ReliabilityGrade.RELIABLE &&
            report.sensory.provisionalVeqv in 15.0f..24.99f
        val interval = ClinicalFusion.screenIntervalText(report.iwgdfTier, borderline)
        c.drawText(interval.take(56), 78f, 328f, paint(COL_TEXT, 16f, sans))
        val qualifier = when (report.sensory.reliabilityGrade) {
            ReliabilityGrade.RELIABLE -> "Confirm with clinician ABI and 10 g monofilament"
            ReliabilityGrade.UNRELIABLE_RETEST_ADVISED -> "Sensory test not reliable — repeat · Confirm with clinician ABI"
            ReliabilityGrade.INCOMPLETE -> "Sensory axis not assessed · Confirm with clinician ABI"
        }
        c.drawText(qualifier, 78f, 350f, paint(COL_SECONDARY, 13f, sans))

        val idrsColor = when (report.idrsBand) {
            IdrsBand.LOW -> COL_EMERALD
            IdrsBand.MODERATE -> COL_AMBER
            IdrsBand.HIGH -> COL_CORAL
        }
        drawCard(c, 630f, 240f, 550f, 120f, COL_CARD_BG, COL_BORDER)
        c.drawText("MDRF IDRS", 648f, 266f, paint(COL_SECONDARY, 16f, sans))
        c.drawText("${report.idrsScore} / 100   [${report.idrsBand.name}]", 648f, 304f, paint(idrsColor, 28f, bold))
        c.drawText(
            "Risk questionnaire — a blood test is required to diagnose diabetes.",
            648f,
            344f,
            paint(COL_SECONDARY, 14f, sans)
        )
    }

    private fun drawRegion4AxesAndDns(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        sans: Typeface,
        bold: Typeface
    ) {
        // 4a Sensitivity: (60, 376, 550, 224)
        drawCard(c, 60f, 376f, 550f, 224f, COL_CARD_BG, COL_BORDER)
        val s = report.sensory
        if (s.reliabilityGrade == ReliabilityGrade.INCOMPLETE) {
            c.drawText("Sensitivity: Not assessed", 78f, 418f, paint(COL_SECONDARY, 24f, bold))
            c.drawText("Test incomplete — repeat when ready", 78f, 452f, paint(COL_SECONDARY, 18f, sans))
        } else if (s.aboveDeviceRange) {
            c.drawText(
                "≥ ${fmt(s.deviceMaxVeqv, 1)} V-eqv (above phone ceiling)",
                78f,
                416f,
                paint(COL_CORAL, 22f, bold)
            )
            val estTag = if (s.fEstIsMeasured) "" else " est."
            c.drawText(
                "Max pulse missed · extrapolated CI ${fmt(s.ci95LowVeqv, 1)}–${fmt(s.ci95HighVeqv, 1)} V-eqv (${fmt(s.fEstHz, 0)} Hz$estTag)",
                78f,
                450f,
                paint(COL_TEXT, 14f, sans)
            )
            c.drawText(
                "Catch Honesty ${s.catchHonestyPct}% · ${s.reliabilityGrade.name} · ${s.site.name}",
                78f,
                482f,
                paint(COL_TEXT, 16f, sans)
            )
            val maskLabel = if (s.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) {
                "Earphone pink noise"
            } else {
                "Unmasked quiet room"
            }
            c.drawText(
                "Posture: ${s.posture.name} · Masking: $maskLabel",
                78f,
                512f,
                paint(COL_SECONDARY, 15f, sans)
            )
        } else {
            c.drawText(
                "${fmt(s.provisionalVeqv, 1)} V-eqv (95% CI ${fmt(s.ci95LowVeqv, 1)}–${fmt(s.ci95HighVeqv, 1)})",
                78f,
                416f,
                paint(COL_TEXT, 24f, bold)
            )
            val estTag = if (s.fEstIsMeasured) "" else " est."
            c.drawText(
                "${fmt(s.thresholdGrms, 4)} g RMS · ${fmt(s.isoDb, 1)} ISO dB · ${fmt(s.estimatedDisplacementUm, 2)} μm (${fmt(s.fEstHz, 0)} Hz$estTag)",
                78f,
                450f,
                paint(COL_TEXT, 16f, sans)
            )
            c.drawText(
                "Catch Honesty ${s.catchHonestyPct}% · ${s.reliabilityGrade.name} · ${s.site.name}",
                78f,
                482f,
                paint(COL_TEXT, 16f, sans)
            )
            val maskLabel = if (s.acousticMasking == AcousticMaskingState.EARPHONES_ACTIVE) {
                "Earphone pink noise"
            } else {
                "Unmasked quiet room"
            }
            c.drawText(
                "Posture: ${s.posture.name} · Masking: $maskLabel",
                78f,
                512f,
                paint(COL_SECONDARY, 15f, sans)
            )
        }
        drawMultiline(
            c,
            "Unvalidated provisional V-eqv index (pending OPD biothesiometer study); raw physical threshold shown in g RMS, ISO dB & μm.",
            78f,
            536f,
            514,
            13f,
            COL_SECONDARY,
            sans,
            maxLines = 3
        )

        // 4b Balance (EO + EC Romberg): (630, 376, 550, 224)
        drawCard(c, 630f, 376f, 550f, 224f, COL_CARD_BG, COL_BORDER)
        val rb = report.romberg
        if (rb == null) {
            c.drawText("Balance: Skipped", 648f, 418f, paint(COL_SECONDARY, 24f, bold))
        } else {
            val rrText = rb.rombergRatio?.let { " · Romberg Ratio ${fmt(it, 2)}x" } ?: " · EC Quick-Demo"
            c.drawText("Stability ${rb.balanceStabilityPct}%$rrText", 648f, 416f, paint(COL_TEXT, 22f, bold))
            c.drawText(
                "EC A95 ${fmt(rb.ellipseArea95Deg2, 2)} deg² · path ${fmt(rb.pathVelocityDegPerSec, 2)} deg/s · RMS ${fmt(rb.rmsSwayDeg, 2)}°",
                648f,
                450f,
                paint(COL_TEXT, 16f, sans)
            )
            rb.eyesOpen?.let { eo ->
                c.drawText(
                    "EO Baseline: Stability ${eo.balanceStabilityPct}% · A95 ${fmt(eo.ellipseArea95Deg2, 2)} deg² · RMS ${fmt(eo.rmsSwayDeg, 2)}°",
                    648f,
                    482f,
                    paint(COL_SECONDARY, 15f, sans)
                )
            }
            c.drawText(
                "Bands: Vis ${fmt(rb.psdVisualPct, 0)}% · Prop ${fmt(rb.psdProprioceptivePct, 0)}% · Trem ${fmt(rb.psdTremorPct, 0)}%",
                648f,
                512f,
                paint(COL_TEXT, 16f, sans)
            )
        }
        c.drawText("Balance screening snapshot — not a fall-risk diagnosis.", 648f, 578f, paint(COL_SECONDARY, 13f, sans))

        // 4c DNS Symptom Override & Foot History Bar: (60, 616, 1120, 140)
        val activeDns = DnsSymptomChecker.activeLabelsEn(report.dnsSymptoms)
        val dnsColor = if (activeDns.isEmpty()) COL_CARD_BG else tintWithAlpha(COL_CORAL, 16)
        val dnsBorder = if (activeDns.isEmpty()) COL_BORDER else COL_CORAL
        drawCard(c, 60f, 616f, 1120f, 140f, dnsColor, dnsBorder)
        c.drawText("Diabetic Neuropathy Symptoms (DNS) & Foot History Intake", 78f, 646f, paint(COL_TEXT, 18f, bold))
        val dnsSummary = if (activeDns.isEmpty()) {
            "Active DNS Symptoms: None reported"
        } else {
            "Active DNS Symptoms (SYMPTOM OVERRIDE): ${activeDns.joinToString(" · ")}"
        }
        c.drawText(dnsSummary, 78f, 682f, paint(if (activeDns.isEmpty()) COL_EMERALD else COL_CORAL, 16f, bold))

        val histItems = buildList {
            if (profile.hasKnownPadOrClaudication) add("Known PAD/claudication")
            if (profile.hasVisibleFootDeformity) add("Visible foot deformity")
            if (profile.hasPriorUlcerOrAmputation) add("Prior ulcer/amputation")
            if (profile.hasEndStageRenalDisease) add("End-stage renal disease")
        }
        val histText = if (histItems.isEmpty()) {
            "IWGDF Foot History: None checked · Acoustic Masking: ${s.acousticMasking.name}"
        } else {
            "IWGDF Foot History: ${histItems.joinToString(" · ")}"
        }
        c.drawText(histText, 78f, 718f, paint(COL_TEXT, 15f, sans))
    }

    private fun drawRegion5Visuals(
        c: Canvas,
        report: ScreeningReport,
        trend: List<TrendPoint>,
        sans: Typeface,
        bold: Typeface
    ) {
        // 5a Trend chart: (60, 772, 740, 300)
        drawCard(c, 60f, 772f, 740f, 300f, Color.WHITE, COL_BORDER)
        c.drawText("6-Month Sensitivity Trend (V-eqv)", 78f, 800f, paint(COL_TEXT, 16f, bold))
        if (report.isSampleRecord) {
            c.drawText("SAMPLE HISTORY", 782f, 800f, paint(COL_CORAL, 14f, bold).apply { textAlign = Paint.Align.RIGHT })
        }
        val plotLeft = 110f
        val plotTop = 816f
        val plotRight = 776f
        val plotBottom = 1044f
        val plotH = plotBottom - plotTop
        fun yForV(v: Float): Float = plotBottom - (v.coerceIn(0f, 50f) / 50f) * plotH
        c.drawRect(plotLeft, yForV(50f), plotRight, yForV(25f), Paint().apply { color = tintWithAlpha(COL_CORAL, 30) })
        c.drawRect(plotLeft, yForV(25f), plotRight, yForV(15f), Paint().apply { color = tintWithAlpha(COL_AMBER, 30) })
        c.drawRect(plotLeft, yForV(15f), plotRight, yForV(0f), Paint().apply { color = tintWithAlpha(COL_EMERALD, 30) })

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_SECONDARY; strokeWidth = 1.5f }
        c.drawLine(plotLeft, plotTop, plotLeft, plotBottom, axisPaint)
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, axisPaint)
        val lblPaint = paint(COL_SECONDARY, 12f, sans).apply { textAlign = Paint.Align.RIGHT }
        for (tick in listOf(0, 15, 25, 50)) {
            c.drawText("$tick", plotLeft - 6f, yForV(tick.toFloat()) + 4f, lblPaint)
        }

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
        val tMin = points.minOf { it.timestampMs }
        val tMax = points.maxOf { it.timestampMs }.coerceAtLeast(tMin + 1L)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COL_ACCENT; strokeWidth = 3f; style = Paint.Style.STROKE
        }
        val whiskerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COL_SECONDARY; strokeWidth = 2f }
        val path = Path()
        points.forEachIndexed { idx, pt ->
            val frac = if (points.size == 1) 0.5f else (pt.timestampMs - tMin).toFloat() / (tMax - tMin).toFloat()
            val px = plotLeft + 20f + frac * (plotRight - plotLeft - 40f)
            val py = yForV(pt.provisionalVeqv)
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
            c.drawLine(px, yForV(pt.ci95LowVeqv), px, yForV(pt.ci95HighVeqv), whiskerPaint)
            val dotColor = when {
                pt.provisionalVeqv >= 25f -> COL_CORAL
                pt.provisionalVeqv >= 15f -> COL_AMBER
                else -> COL_EMERALD
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor; style = Paint.Style.FILL }
            c.drawCircle(px, py, 6f, dotPaint)
        }
        if (points.size > 1) c.drawPath(path, linePaint)

        // 5b Sway ellipse: (820, 772, 360, 300)
        drawCard(c, 820f, 772f, 360f, 300f, Color.WHITE, COL_BORDER)
        c.drawText("Romberg Sway (±5°)", 838f, 800f, paint(COL_TEXT, 16f, bold))
        val cx = 1000f
        val cy = 936f
        val rad = 104f
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COL_BORDER; style = Paint.Style.STROKE; strokeWidth = 1.5f
        }
        c.drawCircle(cx, cy, rad, gridPaint)
        c.drawCircle(cx, cy, rad * 0.5f, gridPaint)
        c.drawLine(cx - rad, cy, cx + rad, cy, gridPaint)
        c.drawLine(cx, cy - rad, cx, cy + rad, gridPaint)
        report.romberg?.let { rb ->
            val pxPerDeg = rad / 5f
            rb.eyesOpen?.let { eo ->
                val eoRx = (eo.semiMajorDeg * pxPerDeg).coerceIn(3f, rad)
                val eoRy = (eo.semiMinorDeg * pxPerDeg).coerceIn(3f, rad)
                val eoStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COL_EMERALD; style = Paint.Style.STROKE; strokeWidth = 2f
                }
                c.save()
                c.rotate(eo.ellipseAngleDeg, cx, cy)
                c.drawOval(RectF(cx - eoRx, cy - eoRy, cx + eoRx, cy + eoRy), eoStroke)
                c.restore()
            }
            val rx = (rb.semiMajorDeg * pxPerDeg).coerceIn(4f, rad)
            val ry = (rb.semiMinorDeg * pxPerDeg).coerceIn(4f, rad)
            val ellFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintWithAlpha(COL_ACCENT, 48) }
            val ellStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COL_ACCENT; style = Paint.Style.STROKE; strokeWidth = 3f
            }
            c.save()
            c.rotate(rb.ellipseAngleDeg, cx, cy)
            val oval = RectF(cx - rx, cy - ry, cx + rx, cy + ry)
            c.drawOval(oval, ellFill)
            c.drawOval(oval, ellStroke)
            c.restore()
            val legPaint = paint(COL_SECONDARY, 12f, sans)
            c.drawText(if (rb.eyesOpen != null) "Green: EO · Cyan: EC 95% ellipse" else "Cyan: EC 95% ellipse", 838f, 1060f, legPaint)
        } ?: run {
            c.drawText("Skipped", cx, cy + 6f, paint(COL_SECONDARY, 16f, sans).apply { textAlign = Paint.Align.CENTER })
        }
    }

    private fun drawRegion6Flags(c: Canvas, report: ScreeningReport, sans: Typeface, bold: Typeface) {
        drawCard(c, 60f, 1088f, 1120f, 84f, COL_CARD_BG, COL_BORDER)
        c.drawText("Discordance / referral flags", 78f, 1112f, paint(COL_TEXT, 16f, bold))
        if (report.discordanceFlags.isEmpty()) {
            c.drawText("None", 78f, 1144f, paint(COL_SECONDARY, 15f, sans))
            return
        }
        val flagsToShow = report.discordanceFlags.take(4)
        if (flagsToShow.size == 1) {
            val desc = ClinicalFusion.flagTextEn(flagsToShow[0])
            drawMultiline(c, "• $desc", 78f, 1122f, 1080, 14f, COL_CORAL, sans, maxLines = 2)
        } else {
            flagsToShow.forEachIndexed { idx, flag ->
                val col = idx % 2
                val row = idx / 2
                val x = if (col == 0) 78f else 630f
                val y = 1120f + row * 26f
                val desc = ClinicalFusion.flagTextEn(flag)
                drawMultiline(c, "• $desc", x, y, 520, 12.5f, COL_CORAL, sans, maxLines = 2)
            }
        }
    }

    private fun drawRegion7CarePlans(
        c: Canvas,
        report: ScreeningReport,
        sans: Typeface,
        bold: Typeface,
        devanagari: Typeface
    ) {
        val badge = if (report.carePlanSource == "GEMMA_3N_E2B") "Gemma 3n E2B" else "Deterministic Template"
        drawCard(c, 60f, 1188f, 550f, 200f, COL_CARD_BG, COL_BORDER)
        c.drawText("Care checklist — English  [$badge]", 78f, 1214f, paint(COL_TEXT, 16f, bold))
        drawMultiline(c, report.carePlanEn, 78f, 1226f, 514, 15f, COL_TEXT, sans, maxLines = 9)

        drawCard(c, 630f, 1188f, 550f, 200f, COL_CARD_BG, COL_BORDER)
        c.drawText("देखभाल सूची — हिंदी  [$badge]", 648f, 1214f, paint(COL_TEXT, 16f, devanagari))
        drawMultiline(c, report.carePlanHi, 648f, 1226f, 514, 16f, COL_TEXT, devanagari, maxLines = 9)
    }

    private fun drawRegion8Verification(
        c: Canvas,
        report: ScreeningReport,
        profile: PatientProfile,
        sans: Typeface,
        bold: Typeface,
        mono: Typeface
    ) {
        val gender = if (profile.sex == "F") "female" else "male"
        val qrRes = qr.encodeReport(report, gender)
        if (qrRes is Outcome.Ok) {
            val bmp = qr.renderBitmap(qrRes.value.matrix, 300)
            val sharpPaint = Paint().apply { isFilterBitmap = false }
            c.drawBitmap(bmp, null, RectF(60f, 1404f, 360f, 1704f), sharpPaint)
            bmp.recycle()
        } else {
            drawCard(c, 60f, 1404f, 300f, 300f, COL_CARD_BG, COL_BORDER)
            c.drawText("QR unavailable", 210f, 1554f, paint(COL_SECONDARY, 16f, sans).apply { textAlign = Paint.Align.CENTER })
        }

        drawCard(c, 380f, 1404f, 800f, 300f, COL_CARD_BG, COL_BORDER)
        c.drawText("SHA-256", 404f, 1442f, paint(COL_TEXT, 16f, bold))
        val hash = report.sha256Checksum
        c.drawText(hash.take(32), 404f, 1476f, paint(COL_TEXT, 18f, mono))
        c.drawText(hash.drop(32), 404f, 1504f, paint(COL_TEXT, 18f, mono))
        c.drawText(
            "Scan for the offline FHIR R4 bundle (SPARSH1 · Base45 · zlib).",
            404f,
            1556f,
            paint(COL_TEXT, 15f, sans)
        )
        c.drawText(
            "0 bytes left this phone. Blood tests diagnose diabetes; this is a screening summary.",
            404f,
            1592f,
            paint(COL_SECONDARY, 15f, sans)
        )
    }

    private fun drawRegion9Footer(c: Canvas, sans: Typeface) {
        c.drawText(
            "Generated offline by Sparsh 2.0 · Page 1 of 1",
            620f,
            1738f,
            paint(COL_SECONDARY, 14f, sans).apply { textAlign = Paint.Align.CENTER }
        )
    }

    private fun drawSampleWatermark(c: Canvas, bold: Typeface) {
        c.save()
        c.translate(620f, 877f)
        c.rotate(-30f)
        val wm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintWithAlpha(COL_CORAL, 26)
            typeface = bold
            textSize = 120f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("SAMPLE HISTORY", 0f, 40f, wm)
        c.restore()
    }

    private fun drawCard(c: Canvas, x: Float, y: Float, w: Float, h: Float, fill: Int, stroke: Int) {
        val r = RectF(x, y, x + w, y + h)
        c.drawRoundRect(r, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        c.drawRoundRect(r, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke; style = Paint.Style.STROKE; strokeWidth = 1.5f
        })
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
        val sl = StaticLayout.Builder.obtain(text, 0, text.length, tp, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.05f)
            .setMaxLines(maxLines)
            .build()
        c.save()
        c.translate(x, y)
        sl.draw(c)
        c.restore()
    }

    private fun paint(color: Int, size: Float, tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = size
        this.typeface = tf
    }

    private fun tintWithAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun fmt(v: Float, decimals: Int): String = "%.${decimals}f".format(Locale.US, v)

    private fun tierTitle(tier: IwgdfScreeningTier): String = when (tier) {
        IwgdfScreeningTier.TIER_0_VERY_LOW -> "Tier 0 — Very Low Risk"
        IwgdfScreeningTier.TIER_1_LOW -> "Tier 1 — Low Risk"
        IwgdfScreeningTier.TIER_2_MODERATE -> "Tier 2 — Moderate Risk"
        IwgdfScreeningTier.TIER_3_HIGH -> "Tier 3 — High Risk"
    }
}
