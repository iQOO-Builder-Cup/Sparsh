package com.sparsh.dsp

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

data class LesionBox(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val confidence: Float,
    val zoneName: String,
    val maskPixels640: Int
)

data class LesionDetections(
    val boxes: List<LesionBox>,
    val unionMask160: BooleanArray, // 160 * 160 prototype-resolution binary union mask
    val lesionCount: Int,
    val maxLesionConfidence: Float,
    val unionMaskPixels640: Int,
    val lesionAreaPct: Float,
    val coinCalibratedAreaCm2: Float?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LesionDetections) return false
        return boxes == other.boxes &&
            unionMask160.contentEquals(other.unionMask160) &&
            lesionCount == other.lesionCount &&
            maxLesionConfidence == other.maxLesionConfidence &&
            unionMaskPixels640 == other.unionMaskPixels640 &&
            lesionAreaPct == other.lesionAreaPct &&
            coinCalibratedAreaCm2 == other.coinCalibratedAreaCm2
    }

    override fun hashCode(): Int {
        var r = boxes.hashCode()
        r = 31 * r + unionMask160.contentHashCode()
        r = 31 * r + lesionCount
        return r
    }
}

/**
 * Pure Kotlin YOLOv11n-seg post-processor (Section 5.7).
 * Decodes [1, 37, 8400] predictions + [1, 160, 160, 32] prototype masks with NMS, sigmoid mask assembly,
 * 5-zone mapping, and optional ₹10 coin (27.0 mm) area calibration.
 */
class YoloPostProcessor {
    companion object {
        const val INPUT_SIZE = 640
        const val PROTO_SIZE = 160
        const val MASK_DIM = 32
        const val NUM_ANCHORS = 8400
        const val CONF_MIN = 0.35f
        const val NMS_IOU = 0.45f
        const val MASK_THRESHOLD = 0.5f
        const val MAX_DETECTIONS = 10
        const val COIN_DIAMETER_MM = 27.0f

        fun iou(ax1: Float, ay1: Float, ax2: Float, ay2: Float, bx1: Float, by1: Float, bx2: Float, by2: Float): Float {
            val ix1 = max(ax1, bx1)
            val iy1 = max(ay1, by1)
            val ix2 = min(ax2, bx2)
            val iy2 = min(ay2, by2)
            val iw = max(0f, ix2 - ix1)
            val ih = max(0f, iy2 - iy1)
            val inter = iw * ih
            if (inter <= 0f) return 0f
            val areaA = max(0f, ax2 - ax1) * max(0f, ay2 - ay1)
            val areaB = max(0f, bx2 - bx1) * max(0f, by2 - by1)
            val union = areaA + areaB - inter
            return if (union > 0f) inter / union else 0f
        }

        /** Section 5.7 five-zone heuristic mapping (normalised ROI coordinates, toes up; mirrors x for left foot). */
        fun mapZone(normX: Float, normY: Float, isLeftFoot: Boolean = false): String {
            val x = if (isLeftFoot) 1f - normX else normX
            val y = normY
            return when {
                x in 0.50f..0.72f && y in 0.05f..0.22f -> "Hallux"
                x in 0.48f..0.70f && y in 0.22f..0.40f -> "1st Metatarsal"
                x in 0.26f..0.48f && y in 0.18f..0.40f -> "3rd–5th Metatarsal"
                x in 0.30f..0.66f && y in 0.40f..0.68f -> "Midfoot Arch [Baseline]"
                x in 0.34f..0.64f && y in 0.68f..0.94f -> "Heel"
                else -> "Outside guide"
            }
        }

        /** Coin-calibrated area estimate in cm^2 when user aligns the 27 mm ₹10 coin ring (null otherwise). */
        fun areaCm2FromCoinRing(maskPixels640: Int, coinRingDiameterPx640: Float?): Float? {
            if (coinRingDiameterPx640 == null || !coinRingDiameterPx640.isFinite() || coinRingDiameterPx640 <= 1f) {
                return null
            }
            val pxPerMm = coinRingDiameterPx640 / COIN_DIAMETER_MM
            val mm2 = maskPixels640.toFloat() / (pxPerMm * pxPerMm)
            return mm2 / 100f
        }
    }

    /**
     * @param output0 flattened [1, 37, 8400] channel-first array (ch * 8400 + anchor)
     * @param output1 flattened [1, 160, 160, 32] prototype array ((v * 160 + u) * 32 + c)
     */
    fun decode(
        output0: FloatArray,
        output1: FloatArray,
        isLeftFoot: Boolean = false,
        coinRingDiameterPx640: Float? = null,
        numAnchors: Int = NUM_ANCHORS
    ): LesionDetections {
        // Step 1: Filter anchors with confidence >= CONF_MIN
        val candIdx = IntArray(256)
        val candScores = FloatArray(256)
        val candX1 = FloatArray(256)
        val candY1 = FloatArray(256)
        val candX2 = FloatArray(256)
        val candY2 = FloatArray(256)
        var nCand = 0

        for (a in 0 until numAnchors) {
            val score = output0[4 * numAnchors + a]
            if (score >= CONF_MIN && nCand < 256) {
                var cx = output0[0 * numAnchors + a]
                var cy = output0[1 * numAnchors + a]
                var w = output0[2 * numAnchors + a]
                var h = output0[3 * numAnchors + a]
                // Ultralytics TFLite exports sometimes output normalized [0..1] boxes; rescale to 640px if so
                if (w <= 2f && h <= 2f && cx <= 2f && cy <= 2f) {
                    cx *= INPUT_SIZE; cy *= INPUT_SIZE; w *= INPUT_SIZE; h *= INPUT_SIZE
                }
                candIdx[nCand] = a
                candScores[nCand] = score
                candX1[nCand] = (cx - w * 0.5f).coerceIn(0f, INPUT_SIZE.toFloat())
                candY1[nCand] = (cy - h * 0.5f).coerceIn(0f, INPUT_SIZE.toFloat())
                candX2[nCand] = (cx + w * 0.5f).coerceIn(0f, INPUT_SIZE.toFloat())
                candY2[nCand] = (cy + h * 0.5f).coerceIn(0f, INPUT_SIZE.toFloat())
                nCand++
            }
        }

        // Sort candidates descending by score (insertion sort)
        val order = IntArray(nCand) { it }
        for (i in 1 until nCand) {
            val key = order[i]
            val keyScore = candScores[key]
            var j = i - 1
            while (j >= 0 && candScores[order[j]] < keyScore) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = key
        }

        // Step 2: NMS (IoU = 0.45, keep <= 10)
        val kept = IntArray(MAX_DETECTIONS)
        var nKept = 0
        for (i in 0 until nCand) {
            if (nKept >= MAX_DETECTIONS) break
            val cur = order[i]
            var suppressed = false
            for (k in 0 until nKept) {
                val prev = kept[k]
                if (iou(
                        candX1[cur], candY1[cur], candX2[cur], candY2[cur],
                        candX1[prev], candY1[prev], candX2[prev], candY2[prev]
                    ) > NMS_IOU
                ) {
                    suppressed = true
                    break
                }
            }
            if (!suppressed) {
                kept[nKept] = cur
                nKept++
            }
        }

        // Step 3: Decode prototype masks inside each kept box (160x160 -> 4x upsample)
        val unionMask160 = BooleanArray(PROTO_SIZE * PROTO_SIZE)
        val coefs = FloatArray(MASK_DIM)
        val boxes = ArrayList<LesionBox>(nKept)

        for (k in 0 until nKept) {
            val cIdx = kept[k]
            val anchor = candIdx[cIdx]
            for (c in 0 until MASK_DIM) {
                coefs[c] = output0[(5 + c) * numAnchors + anchor]
            }
            val u1 = (candX1[cIdx] * 0.25f).toInt().coerceIn(0, PROTO_SIZE - 1)
            val v1 = (candY1[cIdx] * 0.25f).toInt().coerceIn(0, PROTO_SIZE - 1)
            val u2 = kotlin.math.ceil(candX2[cIdx] * 0.25f).toInt().coerceIn(u1, PROTO_SIZE)
            val v2 = kotlin.math.ceil(candY2[cIdx] * 0.25f).toInt().coerceIn(v1, PROTO_SIZE)

            var boxCells = 0
            var sumU = 0.0
            var sumV = 0.0
            for (v in v1 until v2) {
                val rowBase = v * PROTO_SIZE
                for (u in u1 until u2) {
                    val protoBase = (rowBase + u) * MASK_DIM
                    var dot = 0f
                    var c = 0
                    while (c < MASK_DIM) {
                        dot += coefs[c] * output1[protoBase + c]
                        c++
                    }
                    val prob = 1f / (1f + exp(-dot.coerceIn(-20f, 20f)))
                    if (prob > MASK_THRESHOLD) {
                        unionMask160[rowBase + u] = true
                        boxCells++
                        sumU += u
                        sumV += v
                    }
                }
            }

            val cxNorm = if (boxCells > 0) ((sumU / boxCells) / PROTO_SIZE).toFloat() else ((candX1[cIdx] + candX2[cIdx]) * 0.5f / INPUT_SIZE)
            val cyNorm = if (boxCells > 0) ((sumV / boxCells) / PROTO_SIZE).toFloat() else ((candY1[cIdx] + candY2[cIdx]) * 0.5f / INPUT_SIZE)
            val zone = mapZone(cxNorm, cyNorm, isLeftFoot)

            boxes += LesionBox(
                x1 = candX1[cIdx],
                y1 = candY1[cIdx],
                x2 = candX2[cIdx],
                y2 = candY2[cIdx],
                confidence = candScores[cIdx],
                zoneName = zone,
                maskPixels640 = boxCells * 16
            )
        }

        var unionCells = 0
        for (b in unionMask160) if (b) unionCells++
        val unionPixels640 = unionCells * 16
        val areaPct = (100.0 * unionPixels640 / (INPUT_SIZE * INPUT_SIZE)).toFloat()
        val maxConf = if (boxes.isNotEmpty()) boxes[0].confidence else 0f
        val areaCm2 = areaCm2FromCoinRing(unionPixels640, coinRingDiameterPx640)

        return LesionDetections(
            boxes = boxes,
            unionMask160 = unionMask160,
            lesionCount = boxes.size,
            maxLesionConfidence = maxConf,
            unionMaskPixels640 = unionPixels640,
            lesionAreaPct = areaPct,
            coinCalibratedAreaCm2 = areaCm2
        )
    }
}
