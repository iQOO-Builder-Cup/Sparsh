package com.sparsh.ai

import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.IwgdfScreeningTier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class CarePlanValidatorTest {

    private val promptJson =
        """{"iwgdfTier":"TIER_3_HIGH","screenEvery":"1-3 months","idrsScore":70,"idrsBand":"HIGH","knownDiabetic":true,"sensitivityVeqv":28.5,"isoDb":125.9,"sensitivityBand":"ELEVATED","reliability":"RELIABLE","acousticMasking":"UNMASKED_QUIET_ROOM","catchHonestyPct":100,"balanceStabilityPct":62,"rombergRatio":1.45,"flags":["PROGRESSIVE_DRIFT"],"symptoms":["Tingling"],"lang":"hi"}"""

    private val fallback = DeterministicCarePlan.render(
        tier = IwgdfScreeningTier.TIER_3_HIGH,
        flags = listOf("PROGRESSIVE_DRIFT"),
        borderlineSensory = false
    )

    private val validRaw = """
        [ENGLISH]
        - See your doctor soon for a full foot examination and protective footwear.
        - Check both feet daily including between the toes using a mirror.
        - Never walk barefoot indoors or outdoors and wear closed shoes.
        Your feet need prompt attention from a doctor every 1-3 months.
        [HINDI]
        - जल्द ही डॉक्टर से पैरों की पूरी जाँच कराएँ और सुरक्षा वाले जूते पहनें।
        - रोज़ दोनों पैरों और उँगलियों के बीच ध्यान से देखें।
        - घर के अंदर या बाहर कभी नंगे पैर न चलें और बंद जूते पहनें।
        कृपया 1-3 महीने में डॉक्टर से नियमित जाँच कराएँ।
    """.trimIndent()

    @Test
    @DisplayName("SAF-04 Valid bilingual plan passes parser and validator V1..V6")
    fun validPlanPasses() {
        val parsed = CarePlanParser.parse(validRaw, "stop")
        assertNotNull(parsed)
        val res = CarePlanValidator.validate(parsed!!, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(res is ValidationResult.Valid, "Expected valid, got $res")
    }

    @Test
    @DisplayName("SAF-04 V1 rejects drug names and dosage strings in English and Hindi")
    fun v1RejectsDrugsAndDoses() {
        val withDrug = validRaw.replace("protective footwear.", "take metformin 500 mg daily.")
        val parsed = CarePlanParser.parse(withDrug, "stop")!!
        val res = CarePlanValidator.validate(parsed, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(res is ValidationResult.Rejected && res.code == "VLM_OUTPUT_REJECTED_V1")

        val withHiDrug = validRaw.replace("सुरक्षा वाले जूते पहनें।", "इंसुलिन लेना शुरू करें।")
        val parsedHi = CarePlanParser.parse(withHiDrug, "stop")!!
        val resHi = CarePlanValidator.validate(parsedHi, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resHi is ValidationResult.Rejected && resHi.code == "VLM_OUTPUT_REJECTED_V1")
    }

    @Test
    @DisplayName("SAF-05 V2 rejects ungrounded numbers including Devanagari digits")
    fun v2RejectsUngroundedNumbers() {
        val withHallucinatedNum = validRaw.replace("Check both feet daily", "Check feet for 45 minutes daily")
        val parsed = CarePlanParser.parse(withHallucinatedNum, "stop")!!
        val res = CarePlanValidator.validate(parsed, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(res is ValidationResult.Rejected && res.code == "VLM_OUTPUT_REJECTED_V2")

        val withDevanagariNum = validRaw.replace("रोज़ दोनों पैरों", "रोज़ ९९ मिनट दोनों पैरों")
        val parsedDev = CarePlanParser.parse(withDevanagariNum, "stop")!!
        val resDev = CarePlanValidator.validate(parsedDev, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resDev is ValidationResult.Rejected && resDev.code == "VLM_OUTPUT_REJECTED_V2")
    }

    @Test
    @DisplayName("SAF-06 V3 and V5 reject diagnostic language and forbidden claims")
    fun v3AndV5RejectDiagnosisAndForbiddenClaims() {
        val withDiag = validRaw.replace("Your feet need prompt attention from a doctor every 1-3 months.", "You have neuropathy so see a doctor.")
        val parsed = CarePlanParser.parse(withDiag, "stop")!!
        val res = CarePlanValidator.validate(parsed, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(res is ValidationResult.Rejected && res.code == "VLM_OUTPUT_REJECTED_V3")

        val withForbiddenGrounded = validRaw.replace("closed shoes.", "closed shoes because Sparsh detects diabetes.")
        val parsedForb = CarePlanParser.parse(withForbiddenGrounded, "stop")!!
        val resForb = CarePlanValidator.validate(parsedForb, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resForb is ValidationResult.Rejected && resForb.code == "VLM_OUTPUT_REJECTED_V5", "Got $resForb")
    }

    @Test
    @DisplayName("SAF-07 V4 enforces tier/flag non-contradiction and doctor referral; V6 checks truncation")
    fun v4AndV6Checks() {
        val reassuring = validRaw.replace("prompt attention from a doctor", "nothing to worry about from a doctor")
        val parsedReassure = CarePlanParser.parse(reassuring, "stop")!!
        val resReassure = CarePlanValidator.validate(parsedReassure, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resReassure is ValidationResult.Rejected && resReassure.code == "VLM_OUTPUT_REJECTED_V4")

        val noDoctorHi = validRaw.replace("डॉक्टर", "मित्र")
        val parsedNoDoc = CarePlanParser.parse(noDoctorHi, "stop")!!
        val resNoDoc = CarePlanValidator.validate(parsedNoDoc, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resNoDoc is ValidationResult.Rejected && resNoDoc.code == "VLM_OUTPUT_REJECTED_V4")

        // Override flag even on TIER_0_VERY_LOW must require doctor referral
        val resOverride = CarePlanValidator.validate(
            parsedNoDoc, promptJson, "12 months", IwgdfScreeningTier.TIER_0_VERY_LOW, fallback,
            flags = listOf(ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW)
        )
        assertTrue(resOverride is ValidationResult.Rejected && resOverride.code == "VLM_OUTPUT_REJECTED_V4")

        // Truncated Hindi on max_tokens keeps EN and falls back to template HI
        val enOnly = validRaw.substringBefore("[HINDI]")
        val parsedTrunc = CarePlanParser.parse(enOnly, "max_tokens")
        assertNotNull(parsedTrunc)
        assertNull(parsedTrunc!!.hindi)
        val resTrunc = CarePlanValidator.validate(parsedTrunc, promptJson, "1-3 months", IwgdfScreeningTier.TIER_3_HIGH, fallback)
        assertTrue(resTrunc is ValidationResult.Valid)
        assertEquals(fallback.hi, (resTrunc as ValidationResult.Valid).plan.hi)
    }

    @Test
    @DisplayName("Deterministic templates render 3 bullets + summary for every tier and pass SAF-01")
    fun allTemplatesValid() {
        val allFlags = listOf(
            ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW,
            ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK,
            ClinicalFusion.FLAG_HIGH_IDRS_UNDIAGNOSED,
            ClinicalFusion.FLAG_LOW_CATCH_HONESTY,
            ClinicalFusion.FLAG_BALANCE_WITHOUT_SENSORY_LOSS,
            ClinicalFusion.FLAG_PROGRESSIVE_DRIFT
        )
        for (tier in IwgdfScreeningTier.entries) {
            val plan = DeterministicCarePlan.render(tier, allFlags, borderlineSensory = false)
            assertEquals(4, plan.en.lines().size, "EN lines for $tier")
            assertEquals(4, plan.hi.lines().size, "HI lines for $tier")
            assertFalse(ForbiddenClaims.containsForbiddenClaim(plan.en))
            assertFalse(ForbiddenClaims.containsForbiddenClaim(plan.hi))
        }
    }

    @Test
    @DisplayName("VoiceExamListener parses bilingual Haan/Nahi and Yes/No offline voice cues")
    fun voiceParserTest() {
        assertEquals(true, VoiceExamListener.parseDecision(listOf("haan felt it")))
        assertEquals(true, VoiceExamListener.parseDecision(listOf("हाँ")))
        assertEquals(false, VoiceExamListener.parseDecision(listOf("nahi")))
        assertEquals(false, VoiceExamListener.parseDecision(listOf("नहीं")))
        assertNull(VoiceExamListener.parseDecision(listOf("maybe background noise")))
    }
}
