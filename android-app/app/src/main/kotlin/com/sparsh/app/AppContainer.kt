package com.sparsh.app

import android.app.Application
import android.os.Build
import android.os.Debug
import com.sparsh.ai.AudioRecorder16k
import com.sparsh.ai.Gemma3nCoPilot
import com.sparsh.ai.OfflineTts
import com.sparsh.ai.VoiceExamListener
import com.sparsh.app.lifecycle.ExamLifecycleManager
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.PlantarVisionResult
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.sensors.AcousticMaskingController
import com.sparsh.sensors.AssetFixtureReplay
import com.sparsh.sensors.DeviceCapabilities
import com.sparsh.sensors.DeviceCapabilityProfiler
import com.sparsh.sensors.DeviceTier
import com.sparsh.sensors.HapticActuator
import com.sparsh.sensors.HapticAttrMode
import com.sparsh.sensors.ImuSource
import com.sparsh.sensors.RealHapticActuator
import com.sparsh.sensors.RealImuSource
import com.sparsh.sensors.VerifiedHapticOverride
import com.sparsh.vault.PdfReportGenerator
import com.sparsh.vault.QrEncoder
import com.sparsh.vault.ReportRepository
import com.sparsh.vault.SparshDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class HalKind { REAL_ANDROID, ASSET_FIXTURE_REPLAY }

interface SparshHal {
    val kind: HalKind
    val haptics: HapticActuator
    val imu: ImuSource
}

data class ExamSessionState(
    val profileId: String? = null,
    val site: ExamSite = ExamSite.HALLUX_RIGHT,
    val posture: ExamPosture = ExamPosture.FLOOR_REST_HOME,
    val demoMode: Boolean = false,
    val useReplayHal: Boolean = false,
    val calibration: CalibrationProfile? = null,
    val sensory: SensoryExamResult? = null,
    val romberg: RombergResult? = null,
    val plantarVision: PlantarVisionResult? = null,
    val symptomChips: List<String> = emptyList(),
    val activeReport: ScreeningReport? = null,
    val activeReportId: String? = null
)

class AppContainer(val app: Application) {

    val settings = SettingsStore(app)
    val telemetry = TelemetryBus(app)
    val capabilities: DeviceCapabilities by lazy { DeviceCapabilityProfiler.probe(app) }

    val mlExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sparsh-ml-thread")
    }

    val lifecycle = ExamLifecycleManager(
        mlExecutor = mlExecutor,
        pssProbeMb = { Debug.getPss() / 1024f },
        onPhaseChanged = { phase, pssMb ->
            telemetry.update { it.copy(lifecyclePhase = phase.name, pssMb = pssMb) }
        }
    )

    val maskingController by lazy { AcousticMaskingController(app, telemetry) }
    val voiceListener by lazy { VoiceExamListener(app) }
    val audioRecorder by lazy { AudioRecorder16k(app) }
    val offlineTts by lazy { OfflineTts(app) }

    val realHapticActuator: RealHapticActuator by lazy {
        val ov = settings.activeVerifiedHapticOverride()
        RealHapticActuator(
            context = app,
            attrMode = ov?.attrMode ?: HapticAttrMode.DEFAULT,
            imuVerifiedLegacyAmp = ov != null,
            allowFixedVibratorFallback = true
        )
    }

    private val realHal: SparshHal by lazy {
        object : SparshHal {
            override val kind = HalKind.REAL_ANDROID
            override val haptics: HapticActuator = realHapticActuator
            override val imu: ImuSource = RealImuSource(app, telemetry)
        }
    }

    fun activeHapticOverride(): VerifiedHapticOverride? =
        settings.activeVerifiedHapticOverride()

    fun isSvptSupportedLive(): Boolean =
        capabilities.hasVibrator || capabilities.deviceTier != DeviceTier.ERM_UNSUPPORTED_GUARD || activeHapticOverride() != null

    fun isReplayEffective(): Boolean =
        settings.replayMode || _session.value.useReplayHal

    fun activeSweepAmps(): IntArray =
        if (!isReplayEffective() && activeHapticOverride()?.lowAmpMode == true) {
            ClinicalConstants.LOW_AMP_SWEEP_AMPS
        } else {
            ClinicalConstants.SWEEP_AMPS
        }

    fun syncRealHapticOverride() {
        val ov = activeHapticOverride()
        realHapticActuator.applyVerifiedOverride(
            imuVerifiedLegacyAmp = ov != null,
            attrMode = ov?.attrMode ?: HapticAttrMode.DEFAULT
        )
    }

    private val replayHal: SparshHal by lazy {
        val assetReplay = AssetFixtureReplay(app.assets, "fixtures")
        object : SparshHal {
            override val kind = HalKind.ASSET_FIXTURE_REPLAY
            override val haptics: HapticActuator = assetReplay.haptics
            override val imu: ImuSource = assetReplay.imu
        }
    }

    fun halForNextExam(): SparshHal {
        val hal = if (isReplayEffective()) replayHal else realHal
        telemetry.update { it.copy(halKind = hal.kind.name) }
        return hal
    }

    fun calibrationDeviceKey(): String =
        if (isReplayEffective()) "${Build.MODEL}-REPLAY" else (Build.MODEL ?: "Android")

    fun isCalibrationValidForCurrentHal(cal: CalibrationProfile): Boolean {
        if (cal.deviceModel != calibrationDeviceKey()) return false
        if (cal.androidApi != Build.VERSION.SDK_INT) return false
        if (!cal.lutAmps.contentEquals(activeSweepAmps())) return false
        if (!isReplayEffective()) {
            if (cal.lraDriverMode == LraDriverMode.UNSUPPORTED) return false
            val liveMode = realHapticActuator.probe().mode
            if (liveMode == LraDriverMode.UNSUPPORTED || cal.lraDriverMode != liveMode) return false
        }
        return true
    }

    private val _calInvalidatedEpoch = MutableStateFlow(0)
    val calInvalidatedEpoch: StateFlow<Int> = _calInvalidatedEpoch

    fun notifyCalibrationsInvalidated() {
        _calInvalidatedEpoch.value = _calInvalidatedEpoch.value + 1
    }

    private val _backgroundStopEpoch = MutableStateFlow(0)
    val backgroundStopEpoch: StateFlow<Int> = _backgroundStopEpoch

    fun notifyBackgroundHardwareReleased() {
        _backgroundStopEpoch.value = _backgroundStopEpoch.value + 1
    }

    val database by lazy { SparshDatabase.build(app) }
    val reports by lazy { ReportRepository(app, database) }
    val qrEncoder = QrEncoder()
    val pdfGenerator by lazy { PdfReportGenerator(app, qrEncoder) }

    val coPilot by lazy {
        Gemma3nCoPilot(
            context = app,
            mlExecutor = mlExecutor,
            phaseBGate = lifecycle,
            telemetry = telemetry
        )
    }

    val soakRunner by lazy { SoakLoopRunner(this) }

    private val _session = MutableStateFlow(ExamSessionState())
    val session: StateFlow<ExamSessionState> = _session

    fun updateSession(transform: (ExamSessionState) -> ExamSessionState) {
        _session.value = transform(_session.value)
    }

    fun resetExamOutputs(keepCalibration: Boolean = true) {
        _session.value = _session.value.copy(
            calibration = if (keepCalibration) _session.value.calibration else null,
            sensory = null,
            romberg = null,
            plantarVision = null,
            symptomChips = emptyList(),
            activeReport = null,
            activeReportId = null
        )
    }

    fun calibrationSummaryJson(cal: CalibrationProfile): String =
        """{"mode":"${cal.lraDriverMode.name}","freqHz":${cal.targetFreqHz},"imuHz":${cal.imuActualHz},"deadzone":${cal.deadzoneAmpMin},"latencyMs":${cal.actuatorLatencyMs},"fitR2":${cal.fitR2}}"""

    fun releasePhaseAHardware() {
        runCatching { realHal.haptics.cancel() }
        runCatching { realHal.imu.stop() }
        runCatching { replayHal.haptics.cancel() }
        runCatching { replayHal.imu.stop() }
        runCatching { maskingController.stop() }
        runCatching { voiceListener.stop() }
    }
}
