package com.sparsh.dsp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import kotlin.math.ln

class PlantarVisionDspTest {

    @Test
    @DisplayName("RP-HIL-06 & ML-YOLO-05 Flash pair perfusion example and YOLO NMS/mask/coin area math")
    fun rpHil06AndYolo() {
        // Section 5.5 single-block worked example
        val baseIdx = ln(0.42 / 0.27)
        val d = PerfusionPairAnalyzer.blockDelta(0.62, 0.40, 0.12, 0.10, baseIdx)
        assertEquals(0.24, d, 0.01)

        // Section 5.7 worked example: NMS IoU 0.574 suppressed, 4800px -> 1.17% & 1.33 cm^2 with 162px coin ring
        assertEquals(0.574f, YoloPostProcessor.iou(272f, 368f, 368f, 432f, 288f, 376f, 384f, 440f), 0.005f)
        val numAnchors = 10
        val out0 = FloatArray(37 * numAnchors)
        val out1 = FloatArray(160 * 160 * 32)
        // Anchor 0: (320, 400, 96, 64), conf 0.62
        out0[0 * numAnchors + 0] = 320f; out0[1 * numAnchors + 0] = 400f
        out0[2 * numAnchors + 0] = 96f; out0[3 * numAnchors + 0] = 64f
        out0[4 * numAnchors + 0] = 0.62f; out0[5 * numAnchors + 0] = 1f
        // Anchor 1: overlapping (336, 408, 96, 64), conf 0.51 -> suppressed
        out0[0 * numAnchors + 1] = 336f; out0[1 * numAnchors + 1] = 408f
        out0[2 * numAnchors + 1] = 96f; out0[3 * numAnchors + 1] = 64f
        out0[4 * numAnchors + 1] = 0.51f; out0[5 * numAnchors + 1] = 1f
        // Set 300 prototype cells inside box [68..92) x [92..108) to positive logit
        var setCount = 0
        for (v in 92 until 108) {
            for (u in 68 until 92) {
                if (setCount < 300) {
                    out1[(v * 160 + u) * 32] = 5f
                    setCount++
                }
            }
        }
        val det = YoloPostProcessor().decode(out0, out1, coinRingDiameterPx640 = 162f, numAnchors = numAnchors)
        assertEquals(1, det.lesionCount)
        assertEquals(4800, det.unionMaskPixels640)
        assertEquals(1.17f, det.lesionAreaPct, 0.02f)
        assertEquals(1.33f, det.coinCalibratedAreaCm2!!, 0.02f)
        assertNull(YoloPostProcessor().decode(out0, out1, coinRingDiameterPx640 = null, numAnchors = numAnchors).coinCalibratedAreaCm2)
    }
}
