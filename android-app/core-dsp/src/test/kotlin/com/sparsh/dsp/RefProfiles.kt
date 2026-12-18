package com.sparsh.dsp

import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.ClinicalConstants
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.PriorExam
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.SensoryExamResult

object RefProfiles {
    val REF_A_RAW_G = floatArrayOf(0f, 0.0006f, 0.0210f, 0.0920f, 0.2000f, 0.1960f, 0.3565f, 0.4480f)

    fun refA(): CalibrationProfile {
        val res = Calibrator().buildProfileFromRaw(
            rawG = REF_A_RAW_G,
            noiseFloorG = 0.0012f,
            fsHz = 400f,
            jitterMs = 0.01f,
            fStarHz = 170.3f,
            deviceModel = "RefDevice",
            androidApi = 36,
            driver = LraDriverMode.API_36_ENVELOPE,
            targetFreqHz = 180f,
            nowMs = 1797483600000L,
            calibrationId = "cal-ref-a-0001",
            actuatorLatencyMs = 10f
        )
        return (res as Outcome.Ok).value
    }

    fun rameshProfile(
        knownDiabetic: Boolean = true,
        dnsSymptoms: DnsSymptoms = DnsSymptoms()
    ): PatientProfile = PatientProfile(
        profileId = "sample-demo-profile",
        displayName = "Sample · Ramesh",
        ageYears = 58,
        sex = "M",
        waistCm = 96f,
        activityLevel = 20,
        familyHistoryPts = 10,
        isKnownDiabetic = knownDiabetic,
        hasKnownPadOrClaudication = false,
        hasVisibleFootDeformity = false,
        hasPriorUlcerOrAmputation = false,
        hasEndStageRenalDisease = false,
        dnsSymptoms = dnsSymptoms,
        preferredLang = "hi",
        isSampleDemoProfile = true
    )

    fun sampleVisit5Report(): ScreeningReport {
        val anchorMs = 1797483600000L // 2026-12-17T05:00:00Z
        val dayMs = 24L * 3600L * 1000L
        val priors = listOf(
            PriorExam(anchorMs - 168 * dayMs, 10.8f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true),
            PriorExam(anchorMs - 126 * dayMs, 11.4f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true),
            PriorExam(anchorMs - 84 * dayMs, 12.1f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true),
            PriorExam(anchorMs - 42 * dayMs, 13.0f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true)
        )
        val eo = RombergPhaseMetrics(
            durationSec = 14f,
            sampleRateHz = 400f,
            rmsSwayDeg = 0.52f,
            ellipseArea95Deg2 = 1.45f,
            semiMajorDeg = 0.80f,
            semiMinorDeg = 0.30f,
            ellipseAngleDeg = 8f,
            pathVelocityDegPerSec = 1.15f,
            psdVisualPct = 42f,
            psdProprioceptivePct = 48f,
            psdTremorPct = 10f,
            balanceStabilityPct = 89
        )
        val ec = RombergPhaseMetrics(
            durationSec = 14f,
            sampleRateHz = 400f,
            rmsSwayDeg = 0.68f,
            ellipseArea95Deg2 = 2.10f,
            semiMajorDeg = 1.0f,
            semiMinorDeg = 0.35f,
            ellipseAngleDeg = 12f,
            pathVelocityDegPerSec = 1.60f,
            psdVisualPct = 35f,
            psdProprioceptivePct = 55f,
            psdTremorPct = 10f,
            balanceStabilityPct = 82
        )
        val inputs = FusionInputs(
            profile = rameshProfile(knownDiabetic = true),
            sensory = SensoryExamResult(
                site = ExamSite.HALLUX_RIGHT,
                thresholdGrms = 0.1897f,
                estimatedDisplacementUm = 2.06f,
                isoDb = QuestPlusEngine.gToIsoDb(0.1897f),
                provisionalVeqv = 14.2f,
                ci95LowVeqv = 11.9f,
                ci95HighVeqv = 16.4f,
                activeTrialsCount = 12,
                rejectedTrialsCount = 0,
                shamTotal = 3,
                shamFalsePositives = 0,
                catchHonestyPct = 100,
                reliabilityGrade = ReliabilityGrade.RELIABLE,
                deviceMaxVeqv = 25.0f,
                aboveDeviceRange = false,
                fEstHz = ClinicalConstants.F_EST_DEFAULT_HZ,
                fEstIsMeasured = false,
                acousticMasking = AcousticMaskingState.UNMASKED_QUIET_ROOM,
                posture = ExamPosture.FLOOR_REST_HOME
            ),
            romberg = RombergEngine.pairedResult(eo, ec),
            priorExams = priors,
            nowMs = anchorMs
        )
        val core = ClinicalFusion.evaluate(inputs)
        val assembled = ClinicalFusion.assemble(
            sessionId = "3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b10",
            inputs = inputs,
            core = core,
            carePlan = CarePlanText("en", "hi", "DETERMINISTIC_TEMPLATE"),
            calibrationSummaryJson = "{}",
            telemetrySnapshotJson = "{}",
            symptomChips = emptyList()
        )
        return (assembled as Outcome.Ok).value
    }
}
