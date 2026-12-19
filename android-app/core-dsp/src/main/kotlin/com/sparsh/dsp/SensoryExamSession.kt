package com.sparsh.dsp

import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.ContactState
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.dsp.model.SensoryTrial
import kotlin.math.pow
import kotlin.math.roundToInt

data class Presentation(
    val index: Int, // 1-based accepted presentation counter
    val cmdAmp: Int,
    val isSham: Boolean
)

/**
 * FR-03: Trial state machine combining QUEST+, physics ratio guard, and sham catch honesty.
 */
class SensoryExamSession(
    private val profile: CalibrationProfile,
    val site: ExamSite,
    seed: Long,
    private val guard: ContactGuard = ContactGuard(),
    val posture: ExamPosture = if (site == ExamSite.FINGERTIP_DEMO) ExamPosture.CORNER_TOUCH_DEMO else ExamPosture.FLOOR_REST_HOME,
    private val rejectOnFreeAir: Boolean = true
) {
    val cfg: QuestPlusConfig = if (site == ExamSite.FINGERTIP_DEMO) {
        QuestPlusConfig.fingertipDemo()
    } else {
        QuestPlusConfig.hallux(site)
    }
    val engine = QuestPlusEngine(profile, cfg)
    val scheduler = ShamScheduler(site, seed)

    private val _trials = mutableListOf<SensoryTrial>()
    val trials: List<SensoryTrial> get() = _trials

    private var acceptedPresentations = 0
    private var activeRealTrials = 0
    private var rejectedTrials = 0
    private var shamTotal = 0
    private var shamFalsePositives = 0
    private var consecutiveTimeouts = 0
    private var consecutiveFreeAir = 0
    private var fullAmpNoCount = 0
    private var fullAmpYesCount = 0
    private var aborted = false

    private var pendingPresentation: Presentation? = null
    private var pendingState: ContactState? = null
    private var pendingGMeas: Float = 0f
    private var pendingGRef: Float = 0f
    private var pendingRatio: Float = 0f

    var pausedForOverDamped: Boolean = false
        private set
    var pausedForTimeout: Boolean = false
        private set
    var freeAirWarningActive: Boolean = false
        private set

    fun nextPresentation(): Presentation {
        val nextIdx = acceptedPresentations + 1
        val isSham = scheduler.isSham(nextIdx)
        val cmdAmp = if (isSham) 0 else engine.nextCmdAmp(activeRealTrials + 1)
        val p = Presentation(index = nextIdx, cmdAmp = cmdAmp, isSham = isSham)
        pendingPresentation = p
        return p
    }

    fun onGuardResult(state: ContactState, features: GuardFeatures): Boolean {
        val p = pendingPresentation ?: return false
        pendingState = state
        pendingGMeas = features.gMeas
        pendingGRef = features.gRef
        pendingRatio = features.ratio

        if (state == ContactState.OPTIMAL_LIGHT_TOUCH) {
            consecutiveFreeAir = 0
            freeAirWarningActive = false
            return true
        }
        if (state == ContactState.FREE_AIR_NO_CONTACT && !rejectOnFreeAir) {
            consecutiveFreeAir = 0
            freeAirWarningActive = false
            return true
        }

        rejectedTrials++
        if (state == ContactState.OVER_DAMPED) {
            pausedForOverDamped = true
        }
        if (state == ContactState.FREE_AIR_NO_CONTACT) {
            consecutiveFreeAir++
            freeAirWarningActive = consecutiveFreeAir >= guard.cfg.freeAirConsecutiveForWarning
        } else {
            consecutiveFreeAir = 0
        }

        _trials += SensoryTrial(
            index = p.index,
            isSham = p.isSham,
            cmdAmp = p.cmdAmp,
            expectedFreeG = features.gRef,
            measuredDeliveredG = features.gMeas,
            transmissionRatio = features.ratio,
            contactState = state,
            accepted = false,
            userFeltYes = null,
            responseSource = null,
            reactionTimeMs = null,
            posteriorMeanLogG = engine.posteriorMeanLogG().toFloat(),
            posteriorStdLogG = engine.posteriorSdLogG().toFloat()
        )
        pendingPresentation = null
        return false
    }

    fun onResponse(feltYes: Boolean, source: String, reactionTimeMs: Long) {
        val p = pendingPresentation ?: return
        consecutiveTimeouts = 0
        acceptedPresentations++

        if (p.isSham) {
            shamTotal++
            if (feltYes) {
                shamFalsePositives++
                engine.onShamFailed(shamFalsePositives, shamTotal)
            }
        } else {
            activeRealTrials++
            if (p.cmdAmp == 255) {
                if (feltYes) fullAmpYesCount++ else fullAmpNoCount++
            }
            engine.update(pendingGMeas, feltYes)
        }

        _trials += SensoryTrial(
            index = p.index,
            isSham = p.isSham,
            cmdAmp = p.cmdAmp,
            expectedFreeG = pendingGRef,
            measuredDeliveredG = if (p.isSham) 0f else pendingGMeas,
            transmissionRatio = pendingRatio,
            contactState = pendingState ?: ContactState.OPTIMAL_LIGHT_TOUCH,
            accepted = true,
            userFeltYes = feltYes,
            responseSource = source,
            reactionTimeMs = reactionTimeMs,
            posteriorMeanLogG = engine.posteriorMeanLogG().toFloat(),
            posteriorStdLogG = engine.posteriorSdLogG().toFloat()
        )
        pendingPresentation = null
    }

    fun onTimeout() {
        consecutiveTimeouts++
        if (consecutiveTimeouts >= 2) {
            pausedForTimeout = true
        }
        pendingPresentation = null
    }

    fun resumeFromPause() {
        pausedForOverDamped = false
        pausedForTimeout = false
        consecutiveTimeouts = 0
    }

    fun abort() {
        aborted = true
    }

    fun isFinished(): Boolean {
        if (aborted) return true
        if (rejectedTrials > guard.cfg.maxRejectedTrials) return true
        return engine.shouldStop(activeRealTrials) && shamTotal >= cfg.shamCount
    }

    fun result(
        fEstHz: Float = if (profile.targetFreqHz.isFinite() && profile.targetFreqHz > 0f) profile.targetFreqHz else ClinicalConstants.F_EST_DEFAULT_HZ,
        fEstIsMeasured: Boolean = false,
        acousticMasking: AcousticMaskingState = AcousticMaskingState.UNMASKED_QUIET_ROOM
    ): SensoryExamResult {
        val ciLogG = DoubleArray(2)
        engine.credibleIntervalLogG(ciLogG)
        val thG = 10.0.pow(engine.posteriorMeanLogG()).toFloat()
        val ciLowG = 10.0.pow(ciLogG[0]).toFloat()
        val ciHighG = 10.0.pow(ciLogG[1]).toFloat()

        val dUm = QuestPlusEngine.gToDisplacementUm(thG, fEstHz)
        val isoDb = QuestPlusEngine.gToIsoDb(thG)
        val vEqv = QuestPlusEngine.gToProvisionalVeqv(thG, fEstHz)
        val ciLowV = QuestPlusEngine.gToProvisionalVeqv(ciLowG, fEstHz)
        val ciHighV = QuestPlusEngine.gToProvisionalVeqv(ciHighG, fEstHz)

        val deviceMaxG = (cfg.coupling * profile.lutGrms[7]).toFloat()
        val deviceMaxV = QuestPlusEngine.gToProvisionalVeqv(deviceMaxG, fEstHz)
        val aboveDeviceRange = fullAmpNoCount >= 3 && fullAmpYesCount == 0

        val catchHonesty = if (shamTotal > 0) {
            ((100.0 * (shamTotal - shamFalsePositives)) / shamTotal).roundToInt()
        } else {
            0
        }

        val grade = when {
            aborted || activeRealTrials < cfg.minTrials || rejectedTrials > guard.cfg.maxRejectedTrials ->
                ReliabilityGrade.INCOMPLETE
            aboveDeviceRange && deviceMaxV < 15f && vEqv < 15f ->
                ReliabilityGrade.INCOMPLETE
            shamTotal > 0 && catchHonesty < 70 ->
                ReliabilityGrade.UNRELIABLE_RETEST_ADVISED
            else ->
                ReliabilityGrade.RELIABLE
        }

        return SensoryExamResult(
            site = site,
            thresholdGrms = thG,
            estimatedDisplacementUm = dUm,
            isoDb = isoDb,
            provisionalVeqv = vEqv,
            ci95LowVeqv = ciLowV,
            ci95HighVeqv = ciHighV,
            activeTrialsCount = activeRealTrials,
            rejectedTrialsCount = rejectedTrials,
            shamTotal = shamTotal,
            shamFalsePositives = shamFalsePositives,
            catchHonestyPct = catchHonesty,
            reliabilityGrade = grade,
            deviceMaxVeqv = deviceMaxV,
            aboveDeviceRange = aboveDeviceRange,
            fEstHz = fEstHz,
            fEstIsMeasured = fEstIsMeasured,
            acousticMasking = acousticMasking,
            posture = posture
        )
    }
}
