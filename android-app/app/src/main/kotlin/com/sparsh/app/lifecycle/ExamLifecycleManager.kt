package com.sparsh.app.lifecycle

import com.sparsh.ai.PhaseBGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicReference

/** Phase A hardware/GPU resource that must close cleanly before Phase B loads the LLM. */
interface PhaseAResource {
    val name: String
    suspend fun closeAndAwait()
}

enum class MemoryPhase {
    IDLE,
    PHASE_A_SENSING,
    BARRIER_CLEAN,
    PHASE_B_VLM
}

/**
 * FR-09 / ADR-05 Two-Phase Memory Lifecycle Manager (camera-free Core edition).
 *
 * Ensures Phase A (high-rate IMU + LRA haptics + earphone masking) is completely stopped and
 * released before Phase B (Gemma 3n E2B INT4 via LiteRT-LM) allocates RAM on the single
 * dedicated mlExecutor thread.
 */
class ExamLifecycleManager(
    private val mlExecutor: ExecutorService,
    private val pssProbeMb: () -> Float,
    private val onPhaseChanged: (MemoryPhase, Float) -> Unit = { _, _ -> }
) : PhaseBGate {

    private val mutex = Mutex()
    private val mlDispatcher = mlExecutor.asCoroutineDispatcher()
    private val activeResource = AtomicReference<AutoCloseable?>(null)
    private val phaseAResources = CopyOnWriteArrayList<PhaseAResource>()

    fun register(resource: PhaseAResource) {
        if (!phaseAResources.contains(resource)) {
            phaseAResources.add(resource)
        }
    }

    fun unregister(resource: PhaseAResource) {
        phaseAResources.remove(resource)
    }

    suspend fun closeCameraAndVision(): Float = closePhaseA()

    @Volatile
    var currentPhase: MemoryPhase = MemoryPhase.IDLE
        private set

    override fun isBarrierCleanOrPhaseB(): Boolean =
        currentPhase == MemoryPhase.BARRIER_CLEAN || currentPhase == MemoryPhase.PHASE_B_VLM

    suspend fun enterPhaseA(): MemoryPhase = mutex.withLock {
        if (currentPhase == MemoryPhase.PHASE_B_VLM || activeResource.get() != null) {
            closeActiveResourceLocked()
        }
        currentPhase = MemoryPhase.PHASE_A_SENSING
        val pss = pssProbeMb()
        onPhaseChanged(currentPhase, pss)
        currentPhase
    }

    suspend fun closePhaseA(releaseHardware: () -> Unit = {}): Float = mutex.withLock {
        for (res in phaseAResources.toList()) {
            runCatching { res.closeAndAwait() }
        }
        withContext(Dispatchers.Default) {
            runCatching { releaseHardware() }
            System.gc()
        }
        currentPhase = MemoryPhase.BARRIER_CLEAN
        val pss = pssProbeMb()
        onPhaseChanged(currentPhase, pss)
        pss
    }

    override suspend fun <T : AutoCloseable> enterPhaseB(loader: () -> T): T = mutex.withLock {
        check(isBarrierCleanOrPhaseB()) {
            "Cannot enter Phase B from $currentPhase without closing Phase A barrier first."
        }
        if (activeResource.get() != null) {
            closeActiveResourceLocked()
        }
        val instance = withContext(mlDispatcher) {
            loader()
        }
        activeResource.set(instance)
        currentPhase = MemoryPhase.PHASE_B_VLM
        onPhaseChanged(currentPhase, pssProbeMb())
        instance
    }

    override suspend fun releaseLlm() = mutex.withLock {
        closeActiveResourceLocked()
        currentPhase = MemoryPhase.BARRIER_CLEAN
        onPhaseChanged(currentPhase, pssProbeMb())
    }

    suspend fun resetToIdle() = mutex.withLock {
        closeActiveResourceLocked()
        currentPhase = MemoryPhase.IDLE
        onPhaseChanged(currentPhase, pssProbeMb())
    }

    private suspend fun closeActiveResourceLocked() {
        val handle = activeResource.getAndSet(null) ?: return
        withContext(mlDispatcher) {
            runCatching { handle.close() }
        }
    }
}
