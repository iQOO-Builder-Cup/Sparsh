package com.sparsh.vault

import androidx.room.withTransaction
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.QuestPlusEngine
import com.sparsh.dsp.RombergEngine
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.PriorExam
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.vault.VaultMappers.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FR-07 Sample 6-Month History Seeder.
 * Inserts "Sample · Ramesh" (profileId = "sample-demo-profile") and 5 visits at -168, -126, -84, -42, 0 days
 * with paired Eyes-Open + Eyes-Closed Romberg balance ratios and ISO dB metrics.
 */
object SampleHistorySeeder {

    const val SAMPLE_PROFILE_ID = "sample-demo-profile"
    const val REFERENCE_ANCHOR_MS = 1_797_483_600_000L
    private const val DAY_MS = 86_400_000L

    private data class VisitSpec(
        val sessionId: String,
        val dayOffset: Int,
        val veqv: Float,
        val ciLo: Float,
        val ciHi: Float,
        val gRms: Float,
        val um: Float,
        val eoRms: Float,
        val ecRms: Float,
        val eoA95: Float,
        val ecA95: Float,
        val vel: Float,
        val eoStab: Int,
        val ecStab: Int
    )

    private val VISITS = listOf(
        VisitSpec("3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b01", -168, 10.8f, 8.7f, 12.8f, 0.1097f, 1.19f, 0.42f, 0.50f, 0.90f, 1.20f, 1.30f, 94, 91),
        VisitSpec("3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b02", -126, 11.4f, 9.3f, 13.5f, 0.1223f, 1.33f, 0.44f, 0.54f, 1.05f, 1.45f, 1.40f, 93, 89),
        VisitSpec("3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b03", -84, 12.1f, 10.0f, 14.3f, 0.1377f, 1.49f, 0.46f, 0.58f, 1.15f, 1.60f, 1.40f, 91, 87),
        VisitSpec("3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b04", -42, 13.0f, 10.8f, 15.3f, 0.1590f, 1.72f, 0.49f, 0.63f, 1.30f, 1.85f, 1.50f, 90, 85),
        VisitSpec("3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b10", 0, 14.2f, 11.9f, 16.4f, 0.1897f, 2.06f, 0.52f, 0.68f, 1.45f, 2.10f, 1.60f, 89, 82)
    )

    fun sampleProfile(): PatientProfile = PatientProfile(
        profileId = SAMPLE_PROFILE_ID,
        displayName = "Sample · Ramesh",
        ageYears = 58,
        sex = "M",
        waistCm = 96f,
        activityLevel = 20,
        familyHistoryPts = 10,
        isKnownDiabetic = true,
        hasKnownPadOrClaudication = false,
        hasVisibleFootDeformity = false,
        hasPriorUlcerOrAmputation = false,
        hasEndStageRenalDisease = false,
        dnsSymptoms = DnsSymptoms(),
        preferredLang = "hi",
        isSampleDemoProfile = true
    )

    suspend fun seed(db: SparshDatabase, anchorMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val anchorSec = (anchorMs / 1000L) * 1000L
        val profile = sampleProfile()
        val builtPriors = ArrayList<PriorExam>(5)

        db.withTransaction {
            db.profileDao().deleteCascade(SAMPLE_PROFILE_ID)
            db.profileDao().insert(
                profile.toEntity(
                    consentAcceptedAtMs = anchorSec - 168L * DAY_MS,
                    createdAtMs = anchorSec - 168L * DAY_MS
                )
            )

            for (v in VISITS) {
                val ts = anchorSec + v.dayOffset.toLong() * DAY_MS
                val sensory = SensoryExamResult(
                    site = ExamSite.HALLUX_RIGHT,
                    thresholdGrms = v.gRms,
                    estimatedDisplacementUm = v.um,
                    isoDb = QuestPlusEngine.gToIsoDb(v.gRms),
                    provisionalVeqv = v.veqv,
                    ci95LowVeqv = v.ciLo,
                    ci95HighVeqv = v.ciHi,
                    activeTrialsCount = 12,
                    rejectedTrialsCount = 0,
                    shamTotal = 3,
                    shamFalsePositives = 0,
                    catchHonestyPct = 100,
                    reliabilityGrade = ReliabilityGrade.RELIABLE,
                    deviceMaxVeqv = 30.9f,
                    aboveDeviceRange = false,
                    fEstHz = 180f,
                    fEstIsMeasured = false,
                    acousticMasking = AcousticMaskingState.UNMASKED_QUIET_ROOM,
                    posture = ExamPosture.FLOOR_REST_HOME
                )
                val eo = RombergPhaseMetrics(
                    durationSec = 15.0f,
                    sampleRateHz = 50.0f,
                    rmsSwayDeg = v.eoRms,
                    ellipseArea95Deg2 = v.eoA95,
                    semiMajorDeg = kotlin.math.sqrt(v.eoA95 / 3.14159f) * 1.2f,
                    semiMinorDeg = kotlin.math.sqrt(v.eoA95 / 3.14159f) * 0.8f,
                    ellipseAngleDeg = 10.0f,
                    pathVelocityDegPerSec = v.vel * 0.75f,
                    psdVisualPct = 46.0f,
                    psdProprioceptivePct = 44.0f,
                    psdTremorPct = 10.0f,
                    balanceStabilityPct = v.eoStab
                )
                val ec = RombergPhaseMetrics(
                    durationSec = 15.0f,
                    sampleRateHz = 50.0f,
                    rmsSwayDeg = v.ecRms,
                    ellipseArea95Deg2 = v.ecA95,
                    semiMajorDeg = kotlin.math.sqrt(v.ecA95 / 3.14159f) * 1.2f,
                    semiMinorDeg = kotlin.math.sqrt(v.ecA95 / 3.14159f) * 0.8f,
                    ellipseAngleDeg = 12.0f,
                    pathVelocityDegPerSec = v.vel,
                    psdVisualPct = 38.0f,
                    psdProprioceptivePct = 50.0f,
                    psdTremorPct = 12.0f,
                    balanceStabilityPct = v.ecStab
                )
                val romberg = RombergEngine.pairedResult(eo, ec)

                val inputs = FusionInputs(
                    profile = profile,
                    sensory = sensory,
                    romberg = romberg,
                    priorExams = builtPriors.toList(),
                    nowMs = ts
                )
                val core = ClinicalFusion.evaluate(inputs)
                val carePlan = sampleCarePlan(hasDrift = ClinicalFusion.FLAG_PROGRESSIVE_DRIFT in core.discordanceFlags)
                val assembled = ClinicalFusion.assemble(
                    sessionId = v.sessionId,
                    inputs = inputs,
                    core = core,
                    carePlan = carePlan,
                    calibrationSummaryJson = """{"mode":"API_36_ENVELOPE","imuHz":400.0,"deadzone":45}""",
                    telemetrySnapshotJson = """{"tx":0,"rx":0,"sample":true}""",
                    symptomChips = emptyList()
                )
                if (assembled is Outcome.Ok) {
                    db.reportDao().insert(assembled.value.toEntity())
                }
                builtPriors.add(
                    PriorExam(
                        timestampMs = ts,
                        provisionalVeqv = v.veqv,
                        site = ExamSite.HALLUX_RIGHT,
                        reliabilityGrade = ReliabilityGrade.RELIABLE,
                        isSampleRecord = true
                    )
                )
            }
        }
    }

    suspend fun clear(db: SparshDatabase) = withContext(Dispatchers.IO) {
        db.profileDao().deleteCascade(SAMPLE_PROFILE_ID)
    }

    private fun sampleCarePlan(hasDrift: Boolean): CarePlanText {
        val en = if (hasDrift) {
            "- Show the trend chart in this report to your doctor at your next visit.\n" +
                "- Repeat this screening in 12 months and keep your regular doctor visits.\n" +
                "- Check both feet every day, including between the toes.\n" +
                "Your screening looks reassuring today; daily foot care keeps it that way."
        } else {
            "- Repeat this screening in 12 months and keep your regular doctor visits.\n" +
                "- Check both feet every day, including between the toes.\n" +
                "- Never walk barefoot; wear well-fitting closed shoes with clean socks.\n" +
                "Your screening looks reassuring today; daily foot care keeps it that way."
        }
        val hi = if (hasDrift) {
            "- अगली मुलाक़ात में इस रिपोर्ट का ट्रेंड चार्ट अपने डॉक्टर को दिखाएँ।\n" +
                "- 12 महीने में यह जाँच दोबारा करें और डॉक्टर से नियमित मिलते रहें।\n" +
                "- रोज़ दोनों पैरों को, उँगलियों के बीच भी, ध्यान से देखें।\n" +
                "आज की जाँच संतोषजनक है; रोज़ पैरों की देखभाल से इसे ऐसा ही बनाए रखें।"
        } else {
            "- 12 महीने में यह जाँच दोबारा करें और डॉक्टर से नियमित मिलते रहें।\n" +
                "- रोज़ दोनों पैरों को, उँगलियों के बीच भी, ध्यान से देखें।\n" +
                "- कभी नंगे पैर न चलें; सही नाप के बंद जूते और साफ़ मोज़े पहनें।\n" +
                "आज की जाँच संतोषजनक है; रोज़ पैरों की देखभाल से इसे ऐसा ही बनाए रखें।"
        }
        return CarePlanText(en = en, hi = hi, source = "DETERMINISTIC_TEMPLATE")
    }
}
