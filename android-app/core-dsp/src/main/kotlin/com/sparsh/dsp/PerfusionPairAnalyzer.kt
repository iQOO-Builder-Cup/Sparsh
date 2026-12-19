package com.sparsh.dsp

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

data class PerfusionAnalysis(
    val baselinePerfusionIndex: Float,
    val maxRelativePerfusionDelta: Float,
    val peakZoneName: String,
    val gridDelta180: FloatArray // 180 * 180 smoothed delta in [-1, 1]
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PerfusionAnalysis) return false
        return baselinePerfusionIndex == other.baselinePerfusionIndex &&
            maxRelativePerfusionDelta == other.maxRelativePerfusionDelta &&
            peakZoneName == other.peakZoneName &&
            gridDelta180.contentEquals(other.gridDelta180)
    }

    override fun hashCode(): Int = baselinePerfusionIndex.hashCode() * 31 + maxRelativePerfusionDelta.hashCode()
}

/**
 * FR-06 pure Kotlin Flash-On minus Flash-Off relative perfusion analyzer (Section 5.5).
 * Computes baseline-normalized log(R/G) relative perfusion shift — never temperature or oxygenation.
 */
object PerfusionPairAnalyzer {
    const val GRID_SIDE = 180
    const val SENSITIVITY = 3.5f
    const val GLARE_LEVEL = 0.95f

    /**
     * Analyzes two square linear RGB frames (each [side * side * 3] floats in [0, 1]).
     * If flashOffLinear is null, single-frame analysis runs on flashOnLinear.
     */
    fun analyze(
        flashOnLinear: FloatArray,
        flashOffLinear: FloatArray?,
        side: Int,
        isLeftFoot: Boolean = false,
        lesionMask160: BooleanArray? = null,
        isLinearInput: Boolean = true
    ): PerfusionAnalysis {
        val blockStep = max(1, side / GRID_SIDE)
        val idxGrid = FloatArray(GRID_SIDE * GRID_SIDE)
        val validGrid = BooleanArray(GRID_SIDE * GRID_SIDE)
        val baselineSamples = DoubleArray(GRID_SIDE * GRID_SIDE)
        var nBase = 0

        for (by in 0 until GRID_SIDE) {
            val py0 = (by * blockStep).coerceAtMost(side - 1)
            val py1 = ((by + 1) * blockStep).coerceAtMost(side)
            val normY = (by + 0.5f) / GRID_SIDE
            for (bx in 0 until GRID_SIDE) {
                val px0 = (bx * blockStep).coerceAtMost(side - 1)
                val px1 = ((bx + 1) * blockStep).coerceAtMost(side)
                val normX = (bx + 0.5f) / GRID_SIDE

                var rOn = 0.0; var gOn = 0.0; var bOn = 0.0
                var rOff = 0.0; var gOff = 0.0; var bOff = 0.0
                var nPx = 0
                for (py in py0 until py1) {
                    val rowBase = py * side
                    for (px in px0 until px1) {
                        val base = (rowBase + px) * 3
                        val ro = toLin(flashOnLinear[base], isLinearInput)
                        val go = toLin(flashOnLinear[base + 1], isLinearInput)
                        val bo = toLin(flashOnLinear[base + 2], isLinearInput)
                        rOn += ro; gOn += go; bOn += bo
                        if (flashOffLinear != null) {
                            rOff += toLin(flashOffLinear[base], isLinearInput)
                            gOff += toLin(flashOffLinear[base + 1], isLinearInput)
                            bOff += toLin(flashOffLinear[base + 2], isLinearInput)
                        }
                        nPx++
                    }
                }
                if (nPx == 0) continue
                rOn /= nPx; gOn /= nPx; bOn /= nPx
                rOff /= nPx; gOff /= nPx; bOff /= nPx

                val glare = max(rOn, max(gOn, bOn)) >= GLARE_LEVEL
                val zone = YoloPostProcessor.mapZone(normX, normY, isLeftFoot)
                val insideSilhouette = zone != "Outside guide"
                val cell = by * GRID_SIDE + bx
                if (glare || !insideSilhouette) {
                    validGrid[cell] = false
                    continue
                }
                val rPure = max(rOn - rOff, 1e-4)
                val gPure = max(gOn - gOff, 1e-4)
                val idx = ln(rPure / gPure).toFloat()
                idxGrid[cell] = idx
                validGrid[cell] = true
                if (zone == "Midfoot Arch [Baseline]") {
                    baselineSamples[nBase] = idx.toDouble()
                    nBase++
                }
            }
        }

        // Fallback if baseline zone had no valid pixels: use median across all valid blocks
        if (nBase == 0) {
            for (c in 0 until GRID_SIDE * GRID_SIDE) {
                if (validGrid[c]) {
                    baselineSamples[nBase] = idxGrid[c].toDouble()
                    nBase++
                }
            }
        }
        val baseline = if (nBase > 0) {
            PrimitiveSort.insertionSort(baselineSamples, nBase)
            PrimitiveSort.percentileSorted(baselineSamples, nBase, 0.5).toFloat()
        } else {
            0f
        }

        val rawDelta = FloatArray(GRID_SIDE * GRID_SIDE)
        for (c in 0 until GRID_SIDE * GRID_SIDE) {
            if (validGrid[c]) {
                rawDelta[c] = ((idxGrid[c] - baseline) * SENSITIVITY).coerceIn(-1f, 1f)
            }
        }

        // 5x5 box smooth over valid blocks
        val smooth = FloatArray(GRID_SIDE * GRID_SIDE)
        var maxAbsDelta = 0f
        var peakZone = "Midfoot Arch [Baseline]"
        for (by in 0 until GRID_SIDE) {
            val normY = (by + 0.5f) / GRID_SIDE
            for (bx in 0 until GRID_SIDE) {
                val cell = by * GRID_SIDE + bx
                if (!validGrid[cell]) continue
                var sum = 0f
                var cnt = 0
                for (dy in -2..2) {
                    val ny = by + dy
                    if (ny !in 0 until GRID_SIDE) continue
                    for (dx in -2..2) {
                        val nx = bx + dx
                        if (nx !in 0 until GRID_SIDE) continue
                        val nc = ny * GRID_SIDE + nx
                        if (validGrid[nc]) {
                            sum += rawDelta[nc]
                            cnt++
                        }
                    }
                }
                val sm = if (cnt > 0) sum / cnt else 0f
                smooth[cell] = sm

                // Exclude pixels inside lesion mask when finding max non-lesion relative perfusion shift
                var insideLesion = false
                if (lesionMask160 != null) {
                    val u = ((bx * YoloPostProcessor.PROTO_SIZE) / GRID_SIDE).coerceIn(0, YoloPostProcessor.PROTO_SIZE - 1)
                    val v = ((by * YoloPostProcessor.PROTO_SIZE) / GRID_SIDE).coerceIn(0, YoloPostProcessor.PROTO_SIZE - 1)
                    insideLesion = lesionMask160[v * YoloPostProcessor.PROTO_SIZE + u]
                }
                if (!insideLesion && abs(sm) > maxAbsDelta) {
                    maxAbsDelta = abs(sm)
                    val normX = (bx + 0.5f) / GRID_SIDE
                    peakZone = YoloPostProcessor.mapZone(normX, normY, isLeftFoot)
                }
            }
        }

        return PerfusionAnalysis(
            baselinePerfusionIndex = baseline,
            maxRelativePerfusionDelta = maxAbsDelta,
            peakZoneName = peakZone,
            gridDelta180 = smooth
        )
    }

    /** Single-block reference helper matching worked example in Section 5.5. */
    fun blockDelta(rOn: Double, gOn: Double, rOff: Double, gOff: Double, baselineIdx: Double): Double {
        val rPure = max(rOn - rOff, 1e-4)
        val gPure = max(gOn - gOff, 1e-4)
        val idx = ln(rPure / gPure)
        return ((idx - baselineIdx) * SENSITIVITY).coerceIn(-1.0, 1.0)
    }

    private fun toLin(v: Float, isLinear: Boolean): Double {
        val c = v.toDouble().coerceIn(1e-4, 1.0)
        return if (isLinear) c else c.pow(2.2)
    }
}
