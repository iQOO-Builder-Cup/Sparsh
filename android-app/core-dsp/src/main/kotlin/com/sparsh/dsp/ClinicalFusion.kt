package com.sparsh.dsp

import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionCore
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.ScreeningReport

/**
 * FR-06: Deterministic Clinical Safety Firewall & Fusion Engine.
 * Computes 100% of numeric scores, screening tiers, and discordance flags before Phase B LLM ever loads.
 */
object ClinicalFusion {
    const val FLAG_BALANCE_WITHOUT_SENSORY_LOSS = "BALANCE_WITHOUT_SENSORY_LOSS"
    const val FLAG_HIGH_IDRS_UNDIAGNOSED = "HIGH_IDRS_UNDIAGNOSED"
    const val FLAG_LOW_CATCH_HONESTY = "LOW_CATCH_HONESTY"
    const val FLAG_OVER_CEILING_ELEVATED_RISK = "OVER_CEILING_ELEVATED_RISK"
    const val FLAG_PROGRESSIVE_DRIFT = "PROGRESSIVE_DRIFT"
    const val FLAG_SYMPTOM_OVERRIDE_REVIEW = "SYMPTOM_OVERRIDE_REVIEW"

    private const val DRIFT_WINDOW_MS: Long = 183L * 24L * 3600L * 1000L

    fun tier(
        lops: Boolean,
        pad: Boolean,
        deformity: Boolean,
        priorUlcer: Boolean,
        esrd: Boolean
    ): IwgdfScreeningTier {
        val hasLopsOrPad = lops || pad
        if (hasLopsOrPad && (priorUlcer || esrd)) return IwgdfScreeningTier.TIER_3_HIGH
        val riskFactorCount = (if (lops) 1 else 0) + (if (pad) 1 else 0) + (if (deformity) 1 else 0)
        if (riskFactorCount >= 2) return IwgdfScreeningTier.TIER_2_MODERATE
        if (hasLopsOrPad) return IwgdfScreeningTier.TIER_1_LOW
        return IwgdfScreeningTier.TIER_0_VERY_LOW
    }

    fun evaluate(inputs: FusionInputs): FusionCore {
        val profile = inputs.profile
        val sensory = inputs.sensory
        val romberg = inputs.romberg

        val idrsScore = IdrsCalculator.score(
            ageYears = profile.ageYears,
            sex = profile.sex,
            waistCm = profile.waistCm,
            activityLevel = profile.activityLevel,
            familyHistoryPts = profile.familyHistoryPts
        )
        val idrsBand = IdrsCalculator.band(idrsScore)

        val isHallux = sensory.site == ExamSite.HALLUX_RIGHT || sensory.site == ExamSite.HALLUX_LEFT
        val isReliableHallux = isHallux && sensory.reliabilityGrade == ReliabilityGrade.RELIABLE

        val lopsProxy = isReliableHallux && (
            sensory.provisionalVeqv >= 25.0f ||
                (sensory.aboveDeviceRange && (sensory.deviceMaxVeqv >= 15.0f || sensory.provisionalVeqv >= 20.0f))
            )
        val borderlineSensory = isReliableHallux &&
            !lopsProxy &&
            sensory.provisionalVeqv >= 15.0f &&
            sensory.provisionalVeqv < 25.0f

        val iwgdfTier = tier(
            lops = lopsProxy,
            pad = profile.hasKnownPadOrClaudication,
            deformity = profile.hasVisibleFootDeformity,
            priorUlcer = profile.hasPriorUlcerOrAmputation,
            esrd = profile.hasEndStageRenalDisease
        )

        val flags = mutableListOf<String>()

        if (romberg != null && !lopsProxy &&
            sensory.reliabilityGrade != ReliabilityGrade.INCOMPLETE &&
            (romberg.balanceStabilityPct < 60 || (romberg.rombergRatio ?: 0f) >= 1.8f)
        ) {
            flags += FLAG_BALANCE_WITHOUT_SENSORY_LOSS
        }
        if (!profile.isKnownDiabetic && idrsScore >= 60) {
            flags += FLAG_HIGH_IDRS_UNDIAGNOSED
        }
        if (sensory.shamTotal > 0 && sensory.catchHonestyPct < 70) {
            flags += FLAG_LOW_CATCH_HONESTY
        }
        if (sensory.aboveDeviceRange) {
            flags += FLAG_OVER_CEILING_ELEVATED_RISK
        }
        if (isReliableHallux) {
            val cutoffMs = inputs.nowMs - DRIFT_WINDOW_MS
            val eligiblePriors = inputs.priorExams.filter {
                (it.site == ExamSite.HALLUX_RIGHT || it.site == ExamSite.HALLUX_LEFT) &&
                    it.reliabilityGrade == ReliabilityGrade.RELIABLE &&
                    it.timestampMs >= cutoffMs &&
                    it.timestampMs < inputs.nowMs
            }
            if (eligiblePriors.size >= 2) {
                val oldest = eligiblePriors.minBy { it.timestampMs }
                if (sensory.provisionalVeqv - oldest.provisionalVeqv >= 3.0f) {
                    flags += FLAG_PROGRESSIVE_DRIFT
                }
            }
        }
        if (DnsSymptomChecker.hasAnyActiveSymptom(profile.dnsSymptoms)) {
            flags += FLAG_SYMPTOM_OVERRIDE_REVIEW
        }
        flags.sort()

        return FusionCore(
            idrsScore = idrsScore,
            idrsBand = idrsBand,
            lopsProxy = lopsProxy,
            borderlineSensory = borderlineSensory,
            iwgdfTier = iwgdfTier,
            discordanceFlags = flags
        )
    }

    fun assemble(
        sessionId: String,
        inputs: FusionInputs,
        core: FusionCore,
        carePlan: CarePlanText,
        calibrationSummaryJson: String,
        telemetrySnapshotJson: String,
        symptomChips: List<String>
    ): Outcome<ScreeningReport> {
        if (!allInputsFinite(inputs)) {
            return Outcome.Unavailable("NON_FINITE_INPUT")
        }
        val truncatedMs = (inputs.nowMs / 1000L) * 1000L
        val draft = ScreeningReport(
            sessionId = sessionId,
            profileId = inputs.profile.profileId,
            timestampMs = truncatedMs,
            isSampleRecord = inputs.profile.isSampleDemoProfile,
            calibrationSummaryJson = calibrationSummaryJson,
            idrsScore = core.idrsScore,
            idrsBand = core.idrsBand,
            iwgdfTier = core.iwgdfTier,
            sensory = inputs.sensory,
            romberg = inputs.romberg,
            dnsSymptoms = inputs.profile.dnsSymptoms,
            discordanceFlags = core.discordanceFlags,
            symptomChips = symptomChips,
            carePlanEn = carePlan.en,
            carePlanHi = carePlan.hi,
            carePlanSource = carePlan.source,
            fhirR4Json = "",
            sha256Checksum = "",
            pdfUri = null,
            telemetrySnapshotJson = telemetrySnapshotJson
        )
        val canonical = CanonicalJson.payload(draft)
        val sha = Sha256.hex(canonical)
        val withHash = draft.copy(sha256Checksum = sha)
        val gender = if (inputs.profile.sex == "F") "female" else "male"
        val fhir = FhirBundleBuilder.build(withHash, gender)
        return Outcome.Ok(withHash.copy(fhirR4Json = fhir))
    }

    fun screenIntervalText(tier: IwgdfScreeningTier, borderlineSensory: Boolean): String = when (tier) {
        IwgdfScreeningTier.TIER_3_HIGH -> "Screen every 1–3 months"
        IwgdfScreeningTier.TIER_2_MODERATE -> "Screen every 3–6 months"
        IwgdfScreeningTier.TIER_1_LOW -> "Screen every 6–12 months"
        IwgdfScreeningTier.TIER_0_VERY_LOW -> if (borderlineSensory) "Screen every 6 months" else "Screen once a year"
    }

    fun screenEveryShort(tier: IwgdfScreeningTier, borderlineSensory: Boolean): String = when (tier) {
        IwgdfScreeningTier.TIER_3_HIGH -> "1-3 months"
        IwgdfScreeningTier.TIER_2_MODERATE -> "3-6 months"
        IwgdfScreeningTier.TIER_1_LOW -> "6-12 months"
        IwgdfScreeningTier.TIER_0_VERY_LOW -> if (borderlineSensory) "6 months" else "12 months"
    }

    fun flagTextEn(flag: String): String = when (flag) {
        FLAG_BALANCE_WITHOUT_SENSORY_LOSS -> "Elevated balance sway despite normal vibration threshold — review fall safety and consult physician."
        FLAG_HIGH_IDRS_UNDIAGNOSED -> "High MDRF IDRS risk score — get a confirmatory HbA1c / blood glucose test."
        FLAG_LOW_CATCH_HONESTY -> "Responses included guessed silent trials; repeat sensory test before acting on score."
        FLAG_OVER_CEILING_ELEVATED_RISK -> "Maximum phone vibration was missed — elevated sensory threshold; confirm with a clinic biothesiometer and 10 g monofilament."
        FLAG_PROGRESSIVE_DRIFT -> "Sensitivity threshold drifted upward vs. earlier screenings — share trend chart with doctor."
        FLAG_SYMPTOM_OVERRIDE_REVIEW -> "Active foot symptoms reported (numbness, tingling, pain, or sore) — seek prompt clinician foot exam regardless of vibration score."
        else -> flag
    }

    fun flagTextHi(flag: String): String = when (flag) {
        FLAG_BALANCE_WITHOUT_SENSORY_LOSS -> "कंपन संवेदना सामान्य होने पर भी संतुलन में अधिक डगमगाहट — गिरने से बचाव पर ध्यान दें और डॉक्टर से सलाह लें।"
        FLAG_HIGH_IDRS_UNDIAGNOSED -> "MDRF IDRS जोखिम स्कोर अधिक है — पुष्टि के लिए HbA1c / ब्लड ग्लूकोज़ की जाँच कराएँ।"
        FLAG_LOW_CATCH_HONESTY -> "कुछ बिना कंपन वाले परीक्षणों में भी \"हाँ\" दबाया गया; स्कोर पर भरोसा करने से पहले संवेदना जाँच दोबारा करें।"
        FLAG_OVER_CEILING_ELEVATED_RISK -> "अधिकतम कंपन भी महसूस नहीं हुआ — संवेदना सीमा अधिक हो सकती है; क्लिनिक में बायोथिसियोमीटर और 10 ग्राम मोनोफिलामेंट से जाँच कराएँ।"
        FLAG_PROGRESSIVE_DRIFT -> "पिछली जाँचों की तुलना में संवेदना की सीमा बढ़ी है — ट्रेंड चार्ट अपने डॉक्टर को दिखाएँ।"
        FLAG_SYMPTOM_OVERRIDE_REVIEW -> "पैरों में सक्रिय लक्षण (सुन्नपन, झुनझुनी, जलन या घाव) दर्ज हुए हैं — स्कोर चाहे सामान्य दिखे, शीघ्र डॉक्टर को पैर दिखाएँ।"
        else -> flag
    }

    private fun allInputsFinite(inputs: FusionInputs): Boolean {
        val s = inputs.sensory
        if (!s.thresholdGrms.isFinite() || !s.estimatedDisplacementUm.isFinite() ||
            !s.isoDb.isFinite() || !s.provisionalVeqv.isFinite() ||
            !s.ci95LowVeqv.isFinite() || !s.ci95HighVeqv.isFinite() ||
            !s.deviceMaxVeqv.isFinite() || !s.fEstHz.isFinite()
        ) return false

        inputs.romberg?.let { r ->
            fun phaseFinite(p: com.sparsh.dsp.model.RombergPhaseMetrics): Boolean =
                p.durationSec.isFinite() && p.sampleRateHz.isFinite() && p.rmsSwayDeg.isFinite() &&
                    p.ellipseArea95Deg2.isFinite() && p.semiMajorDeg.isFinite() && p.semiMinorDeg.isFinite() &&
                    p.ellipseAngleDeg.isFinite() && p.pathVelocityDegPerSec.isFinite() &&
                    p.psdVisualPct.isFinite() && p.psdProprioceptivePct.isFinite() && p.psdTremorPct.isFinite()

            if (!phaseFinite(r.eyesClosed)) return false
            if (r.eyesOpen != null && !phaseFinite(r.eyesOpen)) return false
            if (r.rombergRatio != null && !r.rombergRatio.isFinite()) return false
            if (r.areaRatio != null && !r.areaRatio.isFinite()) return false
        }
        return true
    }
}
