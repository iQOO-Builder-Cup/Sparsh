package com.sparsh.sensors

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import com.sparsh.dsp.Calibrator
import com.sparsh.dsp.ContactGuard
import com.sparsh.dsp.GuardFeatures
import com.sparsh.dsp.QuestPlusEngine
import com.sparsh.dsp.RombergEngine
import com.sparsh.dsp.SensoryExamSession
import com.sparsh.dsp.SweepCapture
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min

sealed interface CalibrationUiState {
    data object Loading : CalibrationUiState
    data class Sweeping(val stepIndex: Int, val cmdAmp: Int, val mode: LraDriverMode) : CalibrationUiState
    data class Result(val profile: CalibrationProfile) : CalibrationUiState
    data class Retry(val code: String, val attempt: Int) : CalibrationUiState
    data class Error(val code: String) : CalibrationUiState
}

data class SensoryUiState(
    val phase: String = "IDLE", // IDLE, STEADY_WAIT, PULSING, RESPONSE, PAUSED_OVERDAMPED, PAUSED_TIMEOUT, COMPLETE, ERROR
    val trialNumber: Int = 0,
    val estimatedTotal: Int = 15,
    val contactState: ContactState = ContactState.OPTIMAL_LIGHT_TOUCH,
    val couplingRatio: Float = 0.75f,
    val marginalCurve: FloatArray = FloatArray(QuestPlusEngine.ALPHA_BINS),
    val freeAirWarning: Boolean = false,
    val lastShamVerified: Boolean = false,
    val pulsingNow: Boolean = false,
    val acousticMasking: AcousticMaskingState = AcousticMaskingState.UNMASKED_QUIET_ROOM,
    val posture: ExamPosture = ExamPosture.FLOOR_REST_HOME,
    val errorCode: String? = null
)

data class RombergUiState(
    val phase: String = "IDLE", // IDLE, COUNTDOWN, CAPTURING, SWITCH_EYES_CLOSED, COMPLETE, ABORTED, ERROR
    val segment: String = "EYES_OPEN", // EYES_OPEN | EYES_CLOSED
    val countdownSec: Int = 3,
    val elapsedSec: Float = 0f,
    val currentApDeg: Float = 0f,
    val currentMlDeg: Float = 0f,
    val pathPoints: List<Pair<Float, Float>> = emptyList(),
    val result: RombergResult? = null,
    val errorCode: String? = null
)

class CalibrationRunner(
    private val haptics: HapticActuator,
    private val imu: ImuSource,
    private val telemetry: TelemetrySink,
    private val calibrator: Calibrator = Calibrator(),
    private val clockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val deviceModel: String = Build.MODEL ?: "Android",
    private val androidApi: Int = Build.VERSION.SDK_INT,
    private val sweepAmps: IntArray = ClinicalConstants.SWEEP_AMPS,
    private val allowFlatActuator: Boolean = true
) {
    fun run(): Flow<CalibrationUiState> = flow {
        emit(CalibrationUiState.Loading)
        val cap = haptics.probe()
        telemetry.update { it.copy(lraDriverMode = cap.mode) }
        if (cap.mode == LraDriverMode.UNSUPPORTED) {
            emit(CalibrationUiState.Error("LRA_UNSUPPORTED"))
            return@flow
        }

        var aliasRetryUsed = false
        var bestMarginProfile: CalibrationProfile? = null
        var attempt = 1
        while (attempt <= 3) {
            val imuStart = imu.start()
            if (imuStart is Outcome.Unavailable) {
                emit(CalibrationUiState.Error(imuStart.code))
                return@flow
            }
            val sweepFreqOverride: Float? = if (aliasRetryUsed && cap.mode == LraDriverMode.API_36_ENVELOPE) {
                val base = if (cap.targetFreqHz.isFinite()) cap.targetFreqHz else ClinicalConstants.F_PATH_A_TARGET_HZ
                val shifted = if (base >= 170f) base - 20f else base + 20f
                shifted.coerceIn(100f, 230f).coerceIn(cap.minFreqHz, cap.maxFreqHz)
            } else {
                null
            }
            try {
                delay(200L)
                val pulseOnNs = LongArray(sweepAmps.size)
                for (slot in sweepAmps.indices) {
                    val amp = sweepAmps[slot]
                    emit(CalibrationUiState.Sweeping(slot, amp, cap.mode))
                    pulseOnNs[slot] = if (amp == 0) {
                        clockNs()
                    } else {
                        haptics.pulse(amp, ClinicalConstants.SWEEP_ON_MS, freqOverrideHz = sweepFreqOverride)
                    }
                    delay((ClinicalConstants.SWEEP_ON_MS + ClinicalConstants.SWEEP_OFF_MS).toLong())
                }
                delay(100L)
                // Wait briefly for slow vendor HAL/IMU batching so slot 7's 140 ms window is in the ring.
                val calNeedEndNs = pulseOnNs[sweepAmps.lastIndex] + ((ClinicalConstants.SWEEP_TRIM_MS + 110) * 1_000_000L)
                var calWaitMs = 0
                while (imu.lastAccelTimestampNs() < calNeedEndNs && calWaitMs < 160) {
                    delay(20L)
                    calWaitMs += 20
                }
                haptics.cancel()

                val targetF = sweepFreqOverride
                    ?: if (cap.targetFreqHz.isFinite()) cap.targetFreqHz else ClinicalConstants.F_EST_DEFAULT_HZ

                val res = withContext(Dispatchers.Default) {
                    calibrator.analyze(
                        capture = SweepCapture(imu.ring, pulseOnNs),
                        deviceModel = deviceModel,
                        androidApi = androidApi,
                        driver = cap.mode,
                        targetFreqHz = targetF,
                        nowMs = clockMs(),
                        sweepAmps = sweepAmps,
                        allowFlatActuator = allowFlatActuator
                    )
                }
                when (res) {
                    is Outcome.Ok -> {
                        val p = res.value
                        val hasAliasEdge = (p.warningFlags and ClinicalConstants.WARN_ALIAS_EDGE) != 0
                        if (hasAliasEdge && !aliasRetryUsed) {
                            aliasRetryUsed = true
                            bestMarginProfile = p
                            telemetry.update { it.copy(lastEventCode = "ALIAS_EDGE_RETRY") }
                            emit(CalibrationUiState.Retry("ALIAS_EDGE", attempt))
                            delay(400L)
                            continue
                        }
                        val chosen = pickLargerNyquistMargin(bestMarginProfile, p)
                        telemetry.update {
                            it.copy(
                                lraDriverMode = chosen.lraDriverMode,
                                deadzoneAmpMin = chosen.deadzoneAmpMin,
                                lraPeakOrAliasHz = chosen.dominantOrAliasHz,
                                actuatorLatencyMs = chosen.actuatorLatencyMs,
                                imuActualHz = chosen.imuActualHz,
                                imuJitterMs = chosen.imuJitterMs
                            )
                        }
                        emit(CalibrationUiState.Result(chosen))
                        return@flow
                    }
                    is Outcome.Retry -> {
                        telemetry.update { it.copy(lastEventCode = res.code) }
                        if (attempt < 3) {
                            emit(CalibrationUiState.Retry(res.code, attempt))
                            attempt++
                            delay(800L)
                        } else {
                            emit(CalibrationUiState.Error(res.code))
                            return@flow
                        }
                    }
                    is Outcome.Unavailable -> {
                        telemetry.update { it.copy(lastEventCode = res.code) }
                        emit(CalibrationUiState.Error(res.code))
                        return@flow
                    }
                }
            } finally {
                haptics.cancel()
                imu.stop()
            }
        }
    }

    private fun pickLargerNyquistMargin(first: CalibrationProfile?, second: CalibrationProfile): CalibrationProfile {
        if (first == null) return second
        val m1 = min(first.imuActualHz * 0.5f - first.dominantOrAliasHz, first.dominantOrAliasHz)
        val m2 = min(second.imuActualHz * 0.5f - second.dominantOrAliasHz, second.dominantOrAliasHz)
        return if (m1 >= m2) first else second
    }
}

class SensoryExamRunner(
    private val haptics: HapticActuator,
    private val imu: ImuSource,
    private val profile: CalibrationProfile,
    private val site: ExamSite,
    private val posture: ExamPosture = if (site == ExamSite.FINGERTIP_DEMO) ExamPosture.CORNER_TOUCH_DEMO else ExamPosture.FLOOR_REST_HOME,
    private val maskingController: AcousticMaskingController? = null,
    seed: Long = System.currentTimeMillis(),
    private val guard: ContactGuard = ContactGuard(),
    private val rejectOnFreeAir: Boolean = false
) {
    private val session = SensoryExamSession(profile, site, seed, guard, posture, rejectOnFreeAir = rejectOnFreeAir)
    private val features = GuardFeatures()
    private val marginalBuf = FloatArray(QuestPlusEngine.ALPHA_BINS)
    private val rng = java.util.Random(seed)
    private val _ui = MutableStateFlow(
        SensoryUiState(
            estimatedTotal = if (site == ExamSite.FINGERTIP_DEMO) 10 else 15,
            acousticMasking = maskingController?.probeMaskingState() ?: AcousticMaskingState.UNMASKED_QUIET_ROOM,
            posture = posture
        )
    )
    val ui: StateFlow<SensoryUiState> = _ui

    @Volatile private var pendingAnswer: CompletableDeferred<Pair<Boolean, String>>? = null
    @Volatile private var resumeGate: CompletableDeferred<Unit>? = null
    @Volatile private var stopped = false

    fun answer(feltYes: Boolean, source: String) {
        pendingAnswer?.complete(feltYes to source)
    }

    fun resumeAfterPause() {
        session.resumeFromPause()
        resumeGate?.complete(Unit)
    }

    fun abort() {
        stopped = true
        session.abort()
        pendingAnswer?.cancel()
        resumeGate?.cancel()
        haptics.cancel()
        imu.stop()
        maskingController?.stop()
    }

    suspend fun run(): Outcome<SensoryExamResult> {
        val imuRes = imu.start()
        if (imuRes is Outcome.Unavailable) {
            _ui.value = _ui.value.copy(phase = "ERROR", errorCode = imuRes.code)
            return Outcome.Unavailable(imuRes.code)
        }
        val initialMask = maskingController?.startIfEarphonesConnected() ?: AcousticMaskingState.UNMASKED_QUIET_ROOM
        _ui.value = _ui.value.copy(acousticMasking = initialMask)

        val tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 60) } catch (_: Throwable) { null }
        try {
            delay(300L)
            var missingWindowStreak = 0
            while (!session.isFinished() && !stopped) {
                val lastNs = imu.lastAccelTimestampNs()
                if (lastNs > 0L && (SystemClock.elapsedRealtimeNanos() - lastNs) > 1_500_000_000L) {
                    _ui.value = _ui.value.copy(phase = "ERROR", errorCode = "IMU_NO_EVENTS")
                    return Outcome.Unavailable("IMU_NO_EVENTS")
                }

                val currentMask = maskingController?.state?.value ?: AcousticMaskingState.UNMASKED_QUIET_ROOM
                val pres = session.nextPresentation()
                session.engine.marginalAlpha(marginalBuf)
                _ui.value = _ui.value.copy(
                    phase = "PULSING",
                    trialNumber = pres.index,
                    pulsingNow = true,
                    marginalCurve = marginalBuf.copyOf(),
                    lastShamVerified = false,
                    acousticMasking = currentMask
                )

                try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 35) } catch (_: Throwable) {}
                val freqOverride = if (profile.lraDriverMode == LraDriverMode.API_36_ENVELOPE && profile.targetFreqHz.isFinite()) {
                    profile.targetFreqHz
                } else {
                    null
                }
                val fireNs = if (pres.isSham) {
                    SystemClock.elapsedRealtimeNanos()
                } else {
                    haptics.pulse(pres.cmdAmp, 500, freqOverrideHz = freqOverride)
                }
                delay(560L)
                // Poll briefly if Binder/HAL startup or IMU batching lags beyond 60 ms.
                val needEndNs = fireNs + 500_000_000L
                var extraWaitMs = 0
                while (!stopped && !pres.isSham && imu.lastAccelTimestampNs() < needEndNs && extraWaitMs < 160) {
                    delay(20L)
                    extraWaitMs += 20
                }

                withContext(Dispatchers.Default) {
                    guard.extract(imu.ring, fireNs, profile, pres.cmdAmp, features)
                }
                val isWindowMissing = features.missingWindow
                val state = guard.classify(features, pres.cmdAmp, pres.isSham, profile.deadzoneAmpMin)
                if (isWindowMissing && !pres.isSham) {
                    missingWindowStreak++
                    _ui.value = _ui.value.copy(pulsingNow = false)
                    if (missingWindowStreak >= 4) {
                        _ui.value = _ui.value.copy(phase = "ERROR", errorCode = "IMU_NO_EVENTS")
                        return Outcome.Unavailable("IMU_NO_EVENTS")
                    }
                    delay(guard.cfg.steadyStateMs.toLong())
                    continue
                }
                missingWindowStreak = 0
                val accepted = session.onGuardResult(state, features)
                _ui.value = _ui.value.copy(
                    pulsingNow = false,
                    contactState = if (!rejectOnFreeAir && state == ContactState.FREE_AIR_NO_CONTACT) {
                        ContactState.OPTIMAL_LIGHT_TOUCH
                    } else {
                        state
                    },
                    couplingRatio = features.ratio.coerceIn(0f, 1.5f),
                    freeAirWarning = session.freeAirWarningActive
                )

                if (!accepted) {
                    if (session.pausedForOverDamped) {
                        _ui.value = _ui.value.copy(phase = "PAUSED_OVERDAMPED")
                        val gate = CompletableDeferred<Unit>()
                        resumeGate = gate
                        try { gate.await() } catch (_: Throwable) { break }
                        resumeGate = null
                    } else {
                        delay(guard.cfg.steadyStateMs.toLong())
                    }
                    continue
                }

                _ui.value = _ui.value.copy(phase = "RESPONSE")
                val ansDef = CompletableDeferred<Pair<Boolean, String>>()
                pendingAnswer = ansDef
                val tAskMs = SystemClock.elapsedRealtime()
                val ans = withTimeoutOrNull(6000L) { ansDef.await() }
                pendingAnswer = null

                if (ans == null) {
                    session.onTimeout()
                    if (session.pausedForTimeout) {
                        _ui.value = _ui.value.copy(phase = "PAUSED_TIMEOUT")
                        val gate = CompletableDeferred<Unit>()
                        resumeGate = gate
                        try { gate.await() } catch (_: Throwable) { break }
                        resumeGate = null
                    }
                    continue
                }

                val rtMs = SystemClock.elapsedRealtime() - tAskMs
                session.onResponse(ans.first, ans.second, rtMs)
                session.engine.marginalAlpha(marginalBuf)
                val shamVerified = pres.isSham && !ans.first
                _ui.value = _ui.value.copy(
                    marginalCurve = marginalBuf.copyOf(),
                    lastShamVerified = shamVerified
                )

                if (!session.isFinished()) {
                    delay((600 + rng.nextInt(501)).toLong())
                }
            }
            val measuredFreq = profile.lraDriverMode == LraDriverMode.API_36_ENVELOPE && profile.targetFreqHz.isFinite()
            val fEst = if (measuredFreq) profile.targetFreqHz else ClinicalConstants.F_EST_DEFAULT_HZ
            val finalMask = maskingController?.state?.value ?: AcousticMaskingState.UNMASKED_QUIET_ROOM
            val res = session.result(fEstHz = fEst, fEstIsMeasured = measuredFreq, acousticMasking = finalMask)
            _ui.value = _ui.value.copy(phase = "COMPLETE")
            return Outcome.Ok(res)
        } finally {
            haptics.cancel()
            imu.stop()
            maskingController?.stop()
            try { tone?.release() } catch (_: Throwable) {}
        }
    }
}

class RombergRunner(
    private val imu: ImuSource,
    private val engine: RombergEngine = RombergEngine()
) {
    private val _ui = MutableStateFlow(RombergUiState())
    val ui: StateFlow<RombergUiState> = _ui

    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        imu.stop()
    }

    suspend fun runPaired(): Outcome<RombergResult> = executeFlow(paired = true)

    suspend fun runEcOnly(): Outcome<RombergResult> = executeFlow(paired = false)

    suspend fun run(): Outcome<RombergResult> = runPaired()

    private suspend fun executeFlow(paired: Boolean): Outcome<RombergResult> {
        cancelled = false
        val tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (_: Throwable) { null }
        val startRes = imu.start()
        if (startRes is Outcome.Unavailable) {
            _ui.value = _ui.value.copy(phase = "ERROR", errorCode = startRes.code)
            return Outcome.Unavailable(startRes.code)
        }
        try {
            val eoMetrics: RombergPhaseMetrics? = if (paired) {
                when (val eo = runSinglePhase("EYES_OPEN", tone)) {
                    is Outcome.Ok -> eo.value
                    is Outcome.Retry -> return eo
                    is Outcome.Unavailable -> return eo
                }
            } else {
                null
            }

            if (paired) {
                _ui.value = _ui.value.copy(phase = "SWITCH_EYES_CLOSED", segment = "EYES_CLOSED", pathPoints = emptyList())
                try { tone?.startTone(ToneGenerator.TONE_PROP_ACK, 250) } catch (_: Throwable) {}
                delay(1500L)
            }

            val ecMetrics = when (val ec = runSinglePhase("EYES_CLOSED", tone)) {
                is Outcome.Ok -> ec.value
                is Outcome.Retry -> return ec
                is Outcome.Unavailable -> return ec
            }

            val finalRes = if (eoMetrics != null) {
                RombergEngine.pairedResult(eoMetrics, ecMetrics)
            } else {
                RombergResult(eyesOpen = null, eyesClosed = ecMetrics, rombergRatio = null, areaRatio = null)
            }
            _ui.value = _ui.value.copy(phase = "COMPLETE", result = finalRes)
            return Outcome.Ok(finalRes)
        } finally {
            imu.stop()
            try { tone?.release() } catch (_: Throwable) {}
        }
    }

    private suspend fun runSinglePhase(segment: String, tone: ToneGenerator?): Outcome<RombergPhaseMetrics> {
        for (sec in 3 downTo 1) {
            if (cancelled) return Outcome.Unavailable("ROMBERG_CANCELLED")
            _ui.value = _ui.value.copy(
                phase = "COUNTDOWN",
                segment = segment,
                countdownSec = sec,
                elapsedSec = 0f,
                currentApDeg = 0f,
                currentMlDeg = 0f,
                pathPoints = emptyList(),
                errorCode = null
            )
            try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120) } catch (_: Throwable) {}
            delay(1000L)
        }
        try { tone?.startTone(ToneGenerator.TONE_PROP_ACK, 200) } catch (_: Throwable) {}

        val ring = imu.ring
        val n0 = ring.size()
        val captureStartNs = if (n0 > 0) ring.timestampAt(n0 - 1) else SystemClock.elapsedRealtimeNanos()
        if (n0 > 0) {
            val avgCount = min(n0, 60)
            var sx = 0.0; var sy = 0.0; var sz = 0.0
            for (k in (n0 - avgCount) until n0) {
                sx += ring.axAt(k); sy += ring.ayAt(k); sz += ring.azAt(k)
            }
            engine.reset((sx / avgCount).toFloat(), (sy / avgCount).toFloat(), (sz / avgCount).toFloat())
        }
        val pts = ArrayList<Pair<Float, Float>>(400).apply { add(0f to 0f) }
        val apMl = FloatArray(2)
        var smoothAp = 0f
        var smoothMl = 0f
        var lastWritten = ring.totalSamplesWritten()
        var lastStepTsNs = captureStartNs
        var accelSpikeStreak = 0
        val totalMs = 15_000L
        val t0 = SystemClock.elapsedRealtime()

        while (!cancelled) {
            val elapsedMs = SystemClock.elapsedRealtime() - t0
            if (elapsedMs >= totalMs) break
            val curWritten = ring.totalSamplesWritten()
            val nNow = ring.size()
            if (curWritten > lastWritten && nNow > 0) {
                val oldestSeq = curWritten - nNow.toLong()
                val startSeq = if (lastWritten > oldestSeq) lastWritten else oldestSeq
                var seq = startSeq
                while (seq < curWritten) {
                    val idx = (seq - oldestSeq).toInt()
                    if (idx in 0 until ring.size()) {
                        val ts = ring.timestampAt(idx)
                        val dtSec = if (lastStepTsNs > 0L && ts > lastStepTsNs) {
                            ((ts - lastStepTsNs) * 1e-9).toFloat().coerceIn(0.0005f, 0.05f)
                        } else {
                            0.0025f
                        }
                        lastStepTsNs = ts
                        val ax = ring.axAt(idx); val ay = ring.ayAt(idx); val az = ring.azAt(idx)
                        if (engine.isAccelSpikeAbort(ax, ay, az)) {
                            accelSpikeStreak++
                            if (accelSpikeStreak >= 5) {
                                _ui.value = _ui.value.copy(phase = "ABORTED", segment = segment, errorCode = "ROMBERG_MOVEMENT_TOO_LARGE")
                                return Outcome.Retry("ROMBERG_MOVEMENT_TOO_LARGE")
                            }
                        } else {
                            accelSpikeStreak = 0
                        }
                        engine.step(ax, ay, az, ring.gxAt(idx), ring.gyAt(idx), ring.gzAt(idx), dtSec)
                        if (engine.deviationFromStartDeg() > engine.cfg.abortDeg) {
                            _ui.value = _ui.value.copy(phase = "ABORTED", segment = segment, errorCode = "ROMBERG_MOVEMENT_TOO_LARGE")
                            return Outcome.Retry("ROMBERG_MOVEMENT_TOO_LARGE")
                        }
                    }
                    seq++
                }
                engine.currentRelativeApMlDeg(apMl)
                smoothAp = 0.45f * apMl[0] + 0.55f * smoothAp
                smoothMl = 0.45f * apMl[1] + 0.55f * smoothMl
                pts += (smoothAp to smoothMl)
                lastWritten = curWritten
            }
            _ui.value = _ui.value.copy(
                phase = "CAPTURING",
                segment = segment,
                elapsedSec = elapsedMs / 1000f,
                currentApDeg = smoothAp,
                currentMlDeg = smoothMl,
                pathPoints = pts.toList()
            )
            delay(40L)
        }
        if (cancelled) return Outcome.Unavailable("ROMBERG_CANCELLED")
        delay(120L)

        try { tone?.startTone(ToneGenerator.TONE_PROP_ACK, 300) } catch (_: Throwable) {}
        val res = withContext(Dispatchers.Default) {
            engine.analyzePhase(ring, captureStartNs)
        }
        when (res) {
            is Outcome.Retry -> _ui.value = _ui.value.copy(phase = "ABORTED", segment = segment, errorCode = res.code)
            is Outcome.Unavailable -> _ui.value = _ui.value.copy(phase = "ERROR", segment = segment, errorCode = res.code)
            is Outcome.Ok -> Unit
        }
        return res
    }
}
