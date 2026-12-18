package com.sparsh.app.lifecycle

import com.sparsh.dsp.ImuRing
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ExamLifecycleManagerTest {

    @Test
    fun phaseBBlockedUntilPhaseABarrierCloses() = runTest {
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "test-ml-thread") }
        try {
            val mgr = ExamLifecycleManager(exec, pssProbeMb = { 180f })
            mgr.enterPhaseA()
            assertEquals(MemoryPhase.PHASE_A_SENSING, mgr.currentPhase)
            assertFalse(mgr.isBarrierCleanOrPhaseB())

            val closedFlag = AtomicBoolean(false)
            val hwReleased = AtomicBoolean(false)
            var thrown = false
            try {
                mgr.enterPhaseB { AutoCloseable { closedFlag.set(true) } }
            } catch (_: IllegalStateException) {
                thrown = true
            }
            assertTrue(thrown, "enterPhaseB must fail while still in PHASE_A_SENSING")

            mgr.closePhaseA { hwReleased.set(true) }
            assertTrue(hwReleased.get())
            assertEquals(MemoryPhase.BARRIER_CLEAN, mgr.currentPhase)

            var loaderThreadName = ""
            mgr.enterPhaseB {
                loaderThreadName = Thread.currentThread().name
                AutoCloseable { closedFlag.set(true) }
            }
            assertEquals("test-ml-thread", loaderThreadName)
            assertEquals(MemoryPhase.PHASE_B_VLM, mgr.currentPhase)

            mgr.releaseLlm()
            assertTrue(closedFlag.get())
            assertEquals(MemoryPhase.BARRIER_CLEAN, mgr.currentPhase)
        } finally {
            exec.shutdownNow()
        }
    }

    @Test
    fun reEnteringPhaseAClosesActiveLlm() = runTest {
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "test-ml-thread-2") }
        try {
            val mgr = ExamLifecycleManager(exec, pssProbeMb = { 200f })
            mgr.closePhaseA {}
            val llmClosed = AtomicBoolean(false)
            mgr.enterPhaseB { AutoCloseable { llmClosed.set(true) } }
            assertEquals(MemoryPhase.PHASE_B_VLM, mgr.currentPhase)

            mgr.enterPhaseA()
            assertTrue(llmClosed.get(), "Re-entering Phase A must close lingering Phase B handle")
            assertEquals(MemoryPhase.PHASE_A_SENSING, mgr.currentPhase)
        } finally {
            exec.shutdownNow()
        }
    }

    @Test
    fun imuRingTotalWrittenMonotonicAcrossWraparound() {
        val ring = ImuRing(16)
        repeat(24) { idx ->
            ring.push(idx * 1_000_000L, idx.toFloat(), 9.8f, 0f, 0f, 0f, 0f)
        }
        assertEquals(16, ring.size())
        assertEquals(24L, ring.totalSamplesWritten())
        assertEquals(15, ring.latestSampleIndex())
        assertEquals(23f, ring.axAt(ring.latestSampleIndex()))
    }
}
