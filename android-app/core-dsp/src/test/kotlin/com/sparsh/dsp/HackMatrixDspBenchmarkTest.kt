package com.sparsh.dsp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HackMatrixDspBenchmarkTest {

    @Test
    fun `contact guard plus quest plus step meets sub-half-ms SLA`() {
        val res = HackMatrixDspBenchmark.runQuestContactBenchmark(iterations = 400, warmup = 400)
        assertEquals(400, res.iterations)
        assertTrue(res.meanMs < 0.50, "Expected meanMs < 0.50 ms, was ${res.meanMs}")
        assertTrue(res.p95Ms < 1.00, "Expected p95Ms < 1.00 ms, was ${res.p95Ms}")
        assertTrue(res.passTarget)
    }

    @Test
    fun `ten thousand imu ring and madgwick steps sustain high throughput`() {
        val res = HackMatrixDspBenchmark.runZeroGcSensorLoopBenchmark(samples = 10_000)
        assertEquals(10_000, res.samplesProcessed)
        assertTrue(res.totalMs < 250.0, "Expected 10k steps < 250 ms, was ${res.totalMs}")
        assertTrue(res.passThroughputTarget)
    }
}
