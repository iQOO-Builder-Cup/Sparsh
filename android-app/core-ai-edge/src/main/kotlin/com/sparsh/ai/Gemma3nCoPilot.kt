package com.sparsh.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

enum class CoPilotAvailability { READY, MODEL_MISSING, MODEL_CORRUPT, LOW_RAM }

sealed interface CoPilotEvent {
    data class Loading(val backend: String) : CoPilotEvent
    data class Partial(val textSoFar: String, val tokensPerSecond: Float) : CoPilotEvent
    data class Done(val plan: CarePlanText, val ttftMs: Long, val tokensPerSecond: Float, val backend: String) : CoPilotEvent
    data class Fallback(val reason: String, val plan: CarePlanText) : CoPilotEvent
}

interface CoPilot {
    fun availability(): CoPilotAvailability
    fun modelFile(): File
    fun generate(request: CarePlanRequest): Flow<CoPilotEvent>
    suspend fun release()
}

interface PhaseBGate {
    fun isBarrierCleanOrPhaseB(): Boolean
    suspend fun <T : AutoCloseable> enterPhaseB(loader: () -> T): T
    suspend fun releaseLlm()
}

/**
 * FR-08 Offline Care Co-Pilot backed by Gemma 3n E2B INT4 via LiteRT-LM 0.20.1.
 * Enforces PowerManager.getThermalHeadroom(10) guard, 2-phase barrier, and V1..V6 validator.
 */
class Gemma3nCoPilot(
    private val context: Context,
    private val mlExecutor: ExecutorService,
    private val phaseBGate: PhaseBGate,
    private val telemetry: TelemetrySink,
    private val forcedAvailRamBytes: () -> Long? = { null },
    private val artificialDelayMs: () -> Long = { 0L },
    private val genTimeoutMsOverride: () -> Long? = { null },
    private val thermalHeadroomProvider: () -> Float = { readThermalHeadroom(context) }
) : CoPilot {

    companion object {
        const val MODEL_FILENAME = "gemma-3n-E2B-it-int4.litertlm"
        const val MIN_MODEL_BYTES = 2L * 1024L * 1024L * 1024L
        const val MIN_AVAIL_RAM_BYTES = (2.5 * 1024.0 * 1024.0 * 1024.0).toLong()
        const val LOAD_TIMEOUT_MS = 45_000L
        const val GEN_TIMEOUT_MS = 25_000L
        const val THERMAL_REDUCE_THRESHOLD = 0.85f
        const val THERMAL_ABORT_THRESHOLD = 0.95f

        fun readThermalHeadroom(context: Context): Float {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0f
            return runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val h = pm?.getThermalHeadroom(10) ?: 0f
                if (h.isFinite() && h >= 0f) h else 0f
            }.getOrDefault(0f)
        }
    }

    private class ManagedEngine(
        val engine: Engine,
        val backendName: String
    ) : AutoCloseable {
        private val closed = AtomicBoolean(false)
        @Volatile var activeConversation: Conversation? = null

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                try {
                    activeConversation?.close()
                } catch (_: Throwable) {
                } finally {
                    activeConversation = null
                }
                try {
                    engine.close()
                } catch (_: Throwable) {
                }
            }
        }

        fun isClosed(): Boolean = closed.get()
    }

    @Volatile private var cachedManaged: ManagedEngine? = null
    @Volatile private var cachedChecksumKey: String? = null
    @Volatile private var cachedChecksumValid: Boolean = false

    override fun modelFile(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(File(base, "models"), MODEL_FILENAME)
    }

    override fun availability(): CoPilotAvailability {
        val forcedRam = forcedAvailRamBytes()
        if (forcedRam != null && forcedRam < MIN_AVAIL_RAM_BYTES) {
            return CoPilotAvailability.LOW_RAM
        }
        val file = modelFile()
        if (artificialDelayMs() > 0L) {
            return CoPilotAvailability.READY
        }
        if (!file.exists()) return CoPilotAvailability.MODEL_MISSING
        if (file.length() < MIN_MODEL_BYTES) return CoPilotAvailability.MODEL_CORRUPT
        if (!verifySidecarSha256(file)) return CoPilotAvailability.MODEL_CORRUPT

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            if (am.isLowRamDevice) return CoPilotAvailability.LOW_RAM
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.availMem < MIN_AVAIL_RAM_BYTES) return CoPilotAvailability.LOW_RAM
        }
        return CoPilotAvailability.READY
    }

    private fun verifySidecarSha256(model: File): Boolean {
        val sidecar = File(model.parentFile, "${model.name}.sha256")
        if (!sidecar.exists()) return true
        val key = "${model.length()}_${model.lastModified()}_${sidecar.lastModified()}"
        if (key == cachedChecksumKey) return cachedChecksumValid

        val expected = try {
            sidecar.readText().trim().split(Regex("""\s+""")).firstOrNull()?.lowercase() ?: ""
        } catch (_: Throwable) {
            return false
        }
        if (expected.length != 64) {
            cachedChecksumKey = key
            cachedChecksumValid = false
            return false
        }

        val actual = try {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1024 * 1024)
            FileInputStream(model).use { fis ->
                while (true) {
                    val r = fis.read(buf)
                    if (r <= 0) break
                    md.update(buf, 0, r)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            return false
        }
        val ok = actual == expected
        cachedChecksumKey = key
        cachedChecksumValid = ok
        return ok
    }

    override fun generate(request: CarePlanRequest): Flow<CoPilotEvent> = channelFlow {
        val borderline = request.report.sensory.reliabilityGrade == ReliabilityGrade.RELIABLE &&
            request.report.sensory.provisionalVeqv in 15.0f..24.99f
        val template = DeterministicCarePlan.render(
            tier = request.report.iwgdfTier,
            flags = request.report.discordanceFlags,
            borderlineSensory = borderline
        )

        if (!phaseBGate.isBarrierCleanOrPhaseB()) {
            send(CoPilotEvent.Fallback("BARRIER_NOT_CLEAN", template))
            return@channelFlow
        }

        val headroom = thermalHeadroomProvider()
        telemetry.update { it.copy(thermalHeadroom = headroom) }
        if (headroom >= THERMAL_ABORT_THRESHOLD) {
            telemetry.update { it.copy(lastEventCode = "THERMAL_THROTTLED") }
            send(CoPilotEvent.Fallback("THERMAL_THROTTLED", template))
            return@channelFlow
        }

        when (availability()) {
            CoPilotAvailability.MODEL_MISSING -> {
                send(CoPilotEvent.Fallback("MODEL_MISSING", template))
                return@channelFlow
            }
            CoPilotAvailability.MODEL_CORRUPT -> {
                send(CoPilotEvent.Fallback("MODEL_CORRUPT", template))
                return@channelFlow
            }
            CoPilotAvailability.LOW_RAM -> {
                send(CoPilotEvent.Fallback("LOW_RAM", template))
                return@channelFlow
            }
            CoPilotAvailability.READY -> Unit
        }

        val thermalThrottledCpuOnly = headroom >= THERMAL_REDUCE_THRESHOLD
        val maxTokens = if (thermalThrottledCpuOnly) 512 else 1024
        val prompt = ClinicalPromptBuilder.build(request)
        send(CoPilotEvent.Loading(if (thermalThrottledCpuOnly) "CPU" else "GPU"))

        val managed = try {
            withTimeout(LOAD_TIMEOUT_MS) {
                val existing = cachedManaged
                if (existing != null && !existing.isClosed()) {
                    existing
                } else {
                    phaseBGate.enterPhaseB {
                        createEngineWithFallback(
                            modelPath = modelFile().absolutePath,
                            cacheDir = context.cacheDir.absolutePath,
                            preferCpuOnly = thermalThrottledCpuOnly,
                            maxNumTokens = maxTokens
                        )
                    }.also { cachedManaged = it }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            telemetry.update { it.copy(vlmBackend = "NONE", vlmTtftMs = 0L, vlmTokensPerSec = 0f, lastEventCode = "VLM_LOAD_FAILED") }
            send(CoPilotEvent.Fallback("VLM_LOAD_FAILED", template))
            return@channelFlow
        }

        send(CoPilotEvent.Loading(managed.backendName))

        val startNs = System.nanoTime()
        var firstTokenNs = 0L
        var tokenChunks = 0
        val accumulated = StringBuilder()

        val streamFailedReason: String? = try {
            withTimeout(genTimeoutMsOverride() ?: GEN_TIMEOUT_MS) {
                val delayMs = artificialDelayMs()
                if (delayMs > 0L) kotlinx.coroutines.delay(delayMs)
                val doneSignal = CompletableDeferred<Unit>()
                mlExecutor.execute {
                    if (managed.isClosed()) {
                        doneSignal.completeExceptionally(IllegalStateException("Engine closed"))
                        return@execute
                    }
                    try {
                        val conv = managed.engine.createConversation(
                            ConversationConfig(
                                systemInstruction = Contents.of(prompt.systemText),
                                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 1.0)
                            )
                        )
                        managed.activeConversation = conv

                        val parts = buildList {
                            prompt.audioWav?.takeIf { it.isNotEmpty() }?.let { add(Content.AudioBytes(it)) }
                            add(Content.Text(prompt.userText))
                        }

                        val callback = object : MessageCallback {
                            override fun onMessage(message: Message) {
                                val chunk = message.toString()
                                if (chunk.isNotEmpty()) {
                                    if (firstTokenNs == 0L) firstTokenNs = System.nanoTime()
                                    accumulated.append(chunk)
                                    tokenChunks++
                                    val elapsedSec = ((System.nanoTime() - startNs) / 1e9).coerceAtLeast(0.05)
                                    trySend(CoPilotEvent.Partial(accumulated.toString(), (tokenChunks / elapsedSec).toFloat()))
                                }
                            }

                            override fun onDone() {
                                doneSignal.complete(Unit)
                            }

                            override fun onError(throwable: Throwable) {
                                doneSignal.completeExceptionally(throwable)
                            }
                        }
                        conv.sendMessageAsync(Contents.of(parts), callback)
                    } catch (t: Throwable) {
                        doneSignal.completeExceptionally(t)
                    }
                }
                try {
                    doneSignal.await()
                } finally {
                    mlExecutor.execute {
                        try {
                            managed.activeConversation?.close()
                        } catch (_: Throwable) {
                        } finally {
                            managed.activeConversation = null
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            "VLM_TIMEOUT"
        }

        if (streamFailedReason != null) {
            telemetry.update { it.copy(lastEventCode = streamFailedReason) }
            send(CoPilotEvent.Fallback(streamFailedReason, template))
            return@channelFlow
        }

        val ttftMs = if (firstTokenNs > startNs) (firstTokenNs - startNs) / 1_000_000L else 0L
        val totalSec = ((System.nanoTime() - startNs) / 1e9).coerceAtLeast(0.05)
        val tps = (tokenChunks / totalSec).toFloat()
        telemetry.update { it.copy(vlmBackend = managed.backendName, vlmTtftMs = ttftMs, vlmTokensPerSec = tps) }

        val parsed = CarePlanParser.parse(accumulated.toString(), "stop")
        if (parsed == null) {
            send(CoPilotEvent.Fallback("VLM_OUTPUT_REJECTED_V6", template))
            return@channelFlow
        }
        when (val res = CarePlanValidator.validate(parsed, prompt.promptJson, prompt.screenEvery, request.report.iwgdfTier, template, request.report.discordanceFlags)) {
            is ValidationResult.Valid -> send(CoPilotEvent.Done(res.plan, ttftMs, tps, managed.backendName))
            is ValidationResult.Rejected -> send(CoPilotEvent.Fallback(res.code, template))
        }
    }

    private fun createEngineWithFallback(
        modelPath: String,
        cacheDir: String,
        preferCpuOnly: Boolean,
        maxNumTokens: Int
    ): ManagedEngine {
        if (!preferCpuOnly) {
            var gpuEngine: Engine? = null
            try {
                val gpuBackend = Backend.GPU()
                val cfg = EngineConfig(
                    modelPath = modelPath,
                    backend = gpuBackend,
                    visionBackend = null,
                    audioBackend = Backend.CPU(),
                    maxNumTokens = maxNumTokens,
                    cacheDir = cacheDir
                )
                gpuEngine = Engine(cfg)
                gpuEngine.initialize()
                return ManagedEngine(gpuEngine, "GPU")
            } catch (_: Throwable) {
                try {
                    gpuEngine?.close()
                } catch (_: Throwable) {
                }
            }
        }
        val cpuBackend = Backend.CPU()
        val cfg = EngineConfig(
            modelPath = modelPath,
            backend = cpuBackend,
            visionBackend = null,
            audioBackend = cpuBackend,
            maxNumTokens = maxNumTokens,
            cacheDir = cacheDir
        )
        val cpuEngine = Engine(cfg)
        cpuEngine.initialize()
        return ManagedEngine(cpuEngine, "CPU")
    }

    override suspend fun release() {
        cachedManaged = null
        phaseBGate.releaseLlm()
    }
}
