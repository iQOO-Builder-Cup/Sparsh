package com.sparsh.dsp.model

enum class LraDriverMode {
    API_36_ENVELOPE,
    API_36_BASIC_ENVELOPE,
    LEGACY_AMP_CONTROL,
    AUDIO_HAPTIC_OGG,
    COMPOSITION_PRIMITIVES,
    UNSUPPORTED
}
enum class ContactState { OPTIMAL_LIGHT_TOUCH, OVER_DAMPED, MOTION_ARTIFACT, FREE_AIR_NO_CONTACT }
enum class ExamSite { HALLUX_RIGHT, HALLUX_LEFT, FINGERTIP_DEMO }
enum class ExamPosture { FLOOR_REST_HOME, CORNER_TOUCH_DEMO }
enum class AcousticMaskingState { EARPHONES_ACTIVE, UNMASKED_QUIET_ROOM }
enum class ReliabilityGrade { RELIABLE, UNRELIABLE_RETEST_ADVISED, INCOMPLETE }
enum class IwgdfScreeningTier { TIER_0_VERY_LOW, TIER_1_LOW, TIER_2_MODERATE, TIER_3_HIGH }
enum class IdrsBand { LOW, MODERATE, HIGH }
enum class MlDelegate { QNN_HTP, GPU, CPU_XNNPACK, NONE }

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Retry(val code: String, val attempt: Int = 1, val maxAttempts: Int = 3) : Outcome<Nothing>
    data class Unavailable(val code: String, val detail: String = "") : Outcome<Nothing>
}

object ClinicalConstants {
    const val G0_MS2: Double = 9.80665
    const val WINDOW_S: Double = 0.100
    const val FFT_N: Int = 256
    const val BAND_FLOOR_HZ: Double = 20.0
    val SWEEP_AMPS: IntArray = intArrayOf(0, 20, 45, 80, 120, 165, 210, 255)
    val LOW_AMP_SWEEP_AMPS: IntArray = intArrayOf(0, 3, 6, 10, 16, 24, 45, 255)
    const val SWEEP_ON_MS: Int = 140
    const val SWEEP_OFF_MS: Int = 100
    const val SWEEP_TRIM_MS: Int = 20
    const val DEADZONE_SNR_DB: Double = 6.0
    const val MIN_G_FREE_255: Double = 0.05
    const val CAL_GYRO_MAX_RAD_S: Double = 1.5
    const val LUT_EPS_G: Float = 1e-6f
    const val EXPECTED_COUPLING: Double = 0.75
    const val F_EST_DEFAULT_HZ: Float = 180.0f
    const val F_PATH_A_TARGET_HZ: Float = 110.0f
    const val K_UM_PER_V2: Double = 0.0102

    const val WARN_ALIAS_EDGE: Int = 1 shl 0
    const val WARN_IMU_RATE_BELOW_OPTIMAL: Int = 1 shl 1
    const val WARN_LIMITED_RANGE: Int = 1 shl 2
    const val WARN_LOW_LINEARITY: Int = 1 shl 3
    const val WARN_COMPRESSED_RANGE: Int = 1 shl 4
    const val WARN_FLAT_ACTUATOR: Int = 1 shl 5
    const val MIN_DYNAMIC_RANGE_RATIO: Double = 1.8
    const val OPTIMAL_DYNAMIC_RANGE_RATIO: Double = 3.5
}

data class DnsSymptoms(
    val hasNumbness: Boolean = false,
    val hasTingling: Boolean = false,
    val hasBurningOrNightPain: Boolean = false,
    val hasActiveFootSore: Boolean = false
)

data class PatientProfile(
    val profileId: String,
    val displayName: String,
    val ageYears: Int,
    val sex: String, // "M" | "F"
    val waistCm: Float,
    val activityLevel: Int, // 0, 10, 20, 30
    val familyHistoryPts: Int, // 0, 10, 20
    val isKnownDiabetic: Boolean,
    val hasKnownPadOrClaudication: Boolean,
    val hasVisibleFootDeformity: Boolean,
    val hasPriorUlcerOrAmputation: Boolean,
    val hasEndStageRenalDisease: Boolean,
    val dnsSymptoms: DnsSymptoms = DnsSymptoms(),
    val preferredLang: String, // "en" | "hi"
    val isSampleDemoProfile: Boolean = false
)

data class CalibrationProfile(
    val calibrationId: String,
    val deviceModel: String,
    val androidApi: Int,
    val lraDriverMode: LraDriverMode,
    val targetFreqHz: Float,
    val imuActualHz: Float,
    val imuJitterMs: Float,
    val dominantOrAliasHz: Float,
    val noiseFloorG: Float,
    val deadzoneAmpMin: Int,
    val lutAmps: IntArray,
    val lutGrms: FloatArray,
    val fitR2: Float,
    val warningFlags: Int,
    val calibratedAtMs: Long,
    val actuatorLatencyMs: Float = 0f,
    val dynamicRangeDb: Float = 0f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CalibrationProfile) return false
        return calibrationId == other.calibrationId &&
            deviceModel == other.deviceModel &&
            androidApi == other.androidApi &&
            lraDriverMode == other.lraDriverMode &&
            targetFreqHz == other.targetFreqHz &&
            imuActualHz == other.imuActualHz &&
            imuJitterMs == other.imuJitterMs &&
            dominantOrAliasHz == other.dominantOrAliasHz &&
            noiseFloorG == other.noiseFloorG &&
            deadzoneAmpMin == other.deadzoneAmpMin &&
            lutAmps.contentEquals(other.lutAmps) &&
            lutGrms.contentEquals(other.lutGrms) &&
            fitR2 == other.fitR2 &&
            warningFlags == other.warningFlags &&
            calibratedAtMs == other.calibratedAtMs &&
            actuatorLatencyMs == other.actuatorLatencyMs &&
            dynamicRangeDb == other.dynamicRangeDb
    }

    override fun hashCode(): Int {
        var result = calibrationId.hashCode()
        result = 31 * result + deviceModel.hashCode()
        result = 31 * result + androidApi
        result = 31 * result + lraDriverMode.hashCode()
        result = 31 * result + targetFreqHz.hashCode()
        result = 31 * result + imuActualHz.hashCode()
        result = 31 * result + imuJitterMs.hashCode()
        result = 31 * result + dominantOrAliasHz.hashCode()
        result = 31 * result + noiseFloorG.hashCode()
        result = 31 * result + deadzoneAmpMin
        result = 31 * result + lutAmps.contentHashCode()
        result = 31 * result + lutGrms.contentHashCode()
        result = 31 * result + fitR2.hashCode()
        result = 31 * result + warningFlags
        result = 31 * result + calibratedAtMs.hashCode()
        result = 31 * result + actuatorLatencyMs.hashCode()
        result = 31 * result + dynamicRangeDb.hashCode()
        return result
    }
}

data class SensoryTrial(
    val index: Int,
    val isSham: Boolean,
    val cmdAmp: Int,
    val expectedFreeG: Float,
    val measuredDeliveredG: Float,
    val transmissionRatio: Float,
    val contactState: ContactState,
    val accepted: Boolean,
    val userFeltYes: Boolean?,
    val responseSource: String?, // "TOUCH" | "VOL_KEY" | "VOICE"
    val reactionTimeMs: Long?,
    val posteriorMeanLogG: Float,
    val posteriorStdLogG: Float
)

data class SensoryExamResult(
    val site: ExamSite,
    val thresholdGrms: Float,
    val estimatedDisplacementUm: Float,
    val isoDb: Float,
    val provisionalVeqv: Float,
    val ci95LowVeqv: Float,
    val ci95HighVeqv: Float,
    val activeTrialsCount: Int,
    val rejectedTrialsCount: Int,
    val shamTotal: Int,
    val shamFalsePositives: Int,
    val catchHonestyPct: Int,
    val reliabilityGrade: ReliabilityGrade,
    val deviceMaxVeqv: Float,
    val aboveDeviceRange: Boolean,
    val fEstHz: Float,
    val fEstIsMeasured: Boolean,
    val acousticMasking: AcousticMaskingState = AcousticMaskingState.UNMASKED_QUIET_ROOM,
    val posture: ExamPosture = ExamPosture.FLOOR_REST_HOME
) {
    companion object {
        fun incomplete(
            site: ExamSite,
            fEstHz: Float = ClinicalConstants.F_EST_DEFAULT_HZ,
            fEstIsMeasured: Boolean = false,
            acousticMasking: AcousticMaskingState = AcousticMaskingState.UNMASKED_QUIET_ROOM,
            posture: ExamPosture = ExamPosture.FLOOR_REST_HOME
        ): SensoryExamResult = SensoryExamResult(
            site = site,
            thresholdGrms = 0f,
            estimatedDisplacementUm = 0f,
            isoDb = 0f,
            provisionalVeqv = 0f,
            ci95LowVeqv = 0f,
            ci95HighVeqv = 0f,
            activeTrialsCount = 0,
            rejectedTrialsCount = 0,
            shamTotal = 0,
            shamFalsePositives = 0,
            catchHonestyPct = 0,
            reliabilityGrade = ReliabilityGrade.INCOMPLETE,
            deviceMaxVeqv = 0f,
            aboveDeviceRange = false,
            fEstHz = fEstHz,
            fEstIsMeasured = fEstIsMeasured,
            acousticMasking = acousticMasking,
            posture = posture
        )
    }
}

data class RombergPhaseMetrics(
    val durationSec: Float,
    val sampleRateHz: Float,
    val rmsSwayDeg: Float,
    val ellipseArea95Deg2: Float,
    val semiMajorDeg: Float,
    val semiMinorDeg: Float,
    val ellipseAngleDeg: Float,
    val pathVelocityDegPerSec: Float,
    val psdVisualPct: Float,
    val psdProprioceptivePct: Float,
    val psdTremorPct: Float,
    val balanceStabilityPct: Int
)

data class RombergResult(
    val eyesOpen: RombergPhaseMetrics?,
    val eyesClosed: RombergPhaseMetrics,
    val rombergRatio: Float?,
    val areaRatio: Float?
) {
    val durationSec: Float get() = eyesClosed.durationSec
    val sampleRateHz: Float get() = eyesClosed.sampleRateHz
    val rmsSwayDeg: Float get() = eyesClosed.rmsSwayDeg
    val ellipseArea95Deg2: Float get() = eyesClosed.ellipseArea95Deg2
    val semiMajorDeg: Float get() = eyesClosed.semiMajorDeg
    val semiMinorDeg: Float get() = eyesClosed.semiMinorDeg
    val ellipseAngleDeg: Float get() = eyesClosed.ellipseAngleDeg
    val pathVelocityDegPerSec: Float get() = eyesClosed.pathVelocityDegPerSec
    val psdVisualPct: Float get() = eyesClosed.psdVisualPct
    val psdProprioceptivePct: Float get() = eyesClosed.psdProprioceptivePct
    val psdTremorPct: Float get() = eyesClosed.psdTremorPct
    val balanceStabilityPct: Int get() = eyesClosed.balanceStabilityPct
}

data class PlantarVisionResult(
    val mode: String, // "FOOT" | "PALM_DEMO"
    val flashAmbientSubtracted: Boolean,
    val baselinePerfusionIndex: Float,
    val maxRelativePerfusionDelta: Float,
    val peakZoneName: String,
    val lesionCount: Int,
    val maxLesionConfidence: Float,
    val lesionAreaPct: Float,
    val coinCalibratedAreaCm2: Float?,
    val activeDelegate: MlDelegate,
    val inferenceMs: Float,
    val roiImageUri: String,
    val overlayImageUri: String
)

data class PriorExam(
    val timestampMs: Long,
    val provisionalVeqv: Float,
    val site: ExamSite,
    val reliabilityGrade: ReliabilityGrade,
    val isSampleRecord: Boolean
)

data class TrendPoint(
    val timestampMs: Long,
    val provisionalVeqv: Float,
    val ci95LowVeqv: Float,
    val ci95HighVeqv: Float,
    val reliabilityGrade: ReliabilityGrade,
    val isSampleRecord: Boolean
)

data class FusionInputs(
    val profile: PatientProfile,
    val sensory: SensoryExamResult,
    val romberg: RombergResult?,
    val priorExams: List<PriorExam>,
    val nowMs: Long
)

data class FusionCore(
    val idrsScore: Int,
    val idrsBand: IdrsBand,
    val lopsProxy: Boolean,
    val borderlineSensory: Boolean,
    val iwgdfTier: IwgdfScreeningTier,
    val discordanceFlags: List<String>
)

data class CarePlanText(
    val en: String,
    val hi: String,
    val source: String
)

data class ScreeningReport(
    val sessionId: String,
    val profileId: String,
    val timestampMs: Long,
    val isSampleRecord: Boolean,
    val calibrationSummaryJson: String,
    val idrsScore: Int,
    val idrsBand: IdrsBand,
    val iwgdfTier: IwgdfScreeningTier,
    val sensory: SensoryExamResult,
    val romberg: RombergResult?,
    val dnsSymptoms: DnsSymptoms = DnsSymptoms(),
    val discordanceFlags: List<String>,
    val symptomChips: List<String>,
    val carePlanEn: String,
    val carePlanHi: String,
    val carePlanSource: String,
    val fhirR4Json: String,
    val sha256Checksum: String,
    val pdfUri: String?,
    val telemetrySnapshotJson: String
) {
    fun withCarePlan(en: String, hi: String, source: String): ScreeningReport =
        copy(carePlanEn = en, carePlanHi = hi, carePlanSource = source)

    fun withPdfUri(uri: String): ScreeningReport =
        copy(pdfUri = uri)
}
