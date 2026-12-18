package com.sparsh.ai

import com.sparsh.dsp.CanonicalJson
import com.sparsh.dsp.DnsSymptomChecker
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.ScreeningReport

data class CarePlanRequest(
    val report: ScreeningReport,
    val isKnownDiabetic: Boolean,
    val audioWav: ByteArray?,
    val symptomChips: List<String>,
    val preferredLang: String
)

data class PromptParts(
    val systemText: String,
    val promptJson: String,
    val screenEvery: String,
    val userText: String,
    val audioWav: ByteArray?
)

/**
 * FR-08 Prompt Assembly and Curated Care Rules.
 * Keeps total input within the 1,024-token budget (~816 input tokens, ~208 output reserve).
 */
object ClinicalPromptBuilder {

    const val USER_TURN_TEXT =
        "Write the care plan now. If audio is attached, it is the person's symptom note; use it only as context."

    private const val PINNED_HEADER =
        "You are Sparsh, a warm, cautious offline diabetic foot-care assistant following IWGDF 2023 and RSSDI India self-care guidance. " +
            "STRICT RULES: (1) NEVER diagnose diabetes, neuropathy, infection, or any disease. " +
            "(2) NEVER alter, recalculate, or contradict the verified numbers or risk tier inside the JSON below. " +
            "(3) NEVER prescribe medications, insulin doses, or antibiotics. " +
            "(4) Use plain, jargon-free 6th-grade language. " +
            "(5) Output ONLY two short sections: [ENGLISH] (3 concise bullet actions + 1 empathetic summary sentence) " +
            "and [HINDI] (natural Devanagari translation of the exact same 3 actions + summary). " +
            "(6) If iwgdfTier is TIER_3_HIGH or flags contain SYMPTOM_OVERRIDE_REVIEW or OVER_CEILING_ELEVATED_RISK, prominently advise seeing a doctor promptly.\n" +
            "Keep each bullet under 14 words. Do not mention any number that is not in the JSON.\n"

    fun curatedRules(tier: IwgdfScreeningTier, flags: List<String>): List<String> {
        val rules = ArrayList<String>(6)
        rules.add("Check both feet every day, including between the toes; use a mirror or ask a family member.")
        rules.add("Never walk barefoot, indoors or outdoors; wear well-fitting closed footwear with socks.")
        when (tier) {
            IwgdfScreeningTier.TIER_0_VERY_LOW, IwgdfScreeningTier.TIER_1_LOW -> {
                rules.add("Wash feet daily, dry between the toes, moisturise dry skin but not between the toes.")
                rules.add("Repeat the screening at the stated interval and keep routine doctor visits.")
            }
            IwgdfScreeningTier.TIER_2_MODERATE, IwgdfScreeningTier.TIER_3_HIGH -> {
                rules.add("Arrange a full foot examination by a doctor or foot clinic and ask about protective footwear.")
                rules.add("Do not cut corns or calluses yourself; do not use heating pads or hot-water bottles on the feet.")
            }
        }
        if ("SYMPTOM_OVERRIDE_REVIEW" in flags && rules.size < 6) {
            rules.add("See a doctor promptly about active foot symptoms regardless of any normal vibration reading.")
        }
        if ("OVER_CEILING_ELEVATED_RISK" in flags && rules.size < 6) {
            rules.add("Confirm sensory status with a clinic biothesiometer and monofilament foot exam.")
        }
        if ("HIGH_IDRS_UNDIAGNOSED" in flags && rules.size < 6) {
            rules.add("Advise a confirmatory HbA1c or fasting blood glucose test at a laboratory.")
        }
        if ("BALANCE_WITHOUT_SENSORY_LOSS" in flags && rules.size < 6) {
            rules.add("Advise fall-safety at home: good lighting, no loose rugs, use handrails.")
        }
        if ("LOW_CATCH_HONESTY" in flags && rules.size < 6) {
            rules.add("Suggest repeating the vibration test in a quiet place before relying on the score.")
        }
        return rules.take(6)
    }

    fun screenEvery(report: ScreeningReport): String {
        val borderline = report.sensory.reliabilityGrade == ReliabilityGrade.RELIABLE &&
            report.sensory.provisionalVeqv in 15.0f..24.99f
        return when (report.iwgdfTier) {
            IwgdfScreeningTier.TIER_3_HIGH -> "1-3 months"
            IwgdfScreeningTier.TIER_2_MODERATE -> "3-6 months"
            IwgdfScreeningTier.TIER_1_LOW -> "6-12 months"
            IwgdfScreeningTier.TIER_0_VERY_LOW -> if (borderline) "6 months" else "12 months"
        }
    }

    fun promptJson(
        report: ScreeningReport,
        isKnownDiabetic: Boolean,
        symptomChips: List<String>,
        lang: String
    ): String {
        val sb = StringBuilder(256)
        sb.append('{')
        sb.append("\"iwgdfTier\":\"").append(report.iwgdfTier.name).append("\",")
        sb.append("\"screenEvery\":\"").append(screenEvery(report)).append("\",")
        sb.append("\"idrsScore\":").append(report.idrsScore).append(',')
        sb.append("\"idrsBand\":\"").append(report.idrsBand.name).append("\",")
        sb.append("\"knownDiabetic\":").append(isKnownDiabetic)
        if (report.sensory.reliabilityGrade != ReliabilityGrade.INCOMPLETE) {
            val v = report.sensory.provisionalVeqv
            val band = when {
                report.sensory.aboveDeviceRange -> "OVER_CEILING"
                v < 15.0f -> "NORMAL"
                v < 25.0f -> "BORDERLINE"
                else -> "ELEVATED"
            }
            sb.append(",\"sensitivityVeqv\":").append(CanonicalJson.fixed(v, 1))
            sb.append(",\"isoDb\":").append(CanonicalJson.fixed(report.sensory.isoDb, 1))
            sb.append(",\"sensitivityBand\":\"").append(band).append('"')
        }
        sb.append(",\"reliability\":\"").append(report.sensory.reliabilityGrade.name).append('"')
        sb.append(",\"acousticMasking\":\"").append(report.sensory.acousticMasking.name).append('"')
        if (report.sensory.shamTotal > 0) {
            sb.append(",\"catchHonestyPct\":").append(report.sensory.catchHonestyPct)
        }
        report.romberg?.let {
            sb.append(",\"balanceStabilityPct\":").append(it.balanceStabilityPct)
            it.rombergRatio?.let { rr ->
                sb.append(",\"rombergRatio\":").append(CanonicalJson.fixed(rr, 2))
            }
        }
        sb.append(",\"flags\":[")
        report.discordanceFlags.forEachIndexed { idx, f ->
            if (idx > 0) sb.append(',')
            sb.append('"').append(f).append('"')
        }
        val mergedSymptoms = (DnsSymptomChecker.activeLabelsEn(report.dnsSymptoms) + symptomChips)
            .filter { it.isNotBlank() && it != "None" }
            .distinct()
        sb.append("],\"symptoms\":[")
        mergedSymptoms.forEachIndexed { idx, c ->
            if (idx > 0) sb.append(',')
            sb.append('"').append(c.replace("\"", "")).append('"')
        }
        sb.append("],\"lang\":\"").append(if (lang == "hi") "hi" else "en").append("\"}")
        return sb.toString()
    }

    fun build(request: CarePlanRequest): PromptParts {
        val rules = curatedRules(request.report.iwgdfTier, request.report.discordanceFlags)
        val json = promptJson(
            report = request.report,
            isKnownDiabetic = request.isKnownDiabetic,
            symptomChips = request.symptomChips,
            lang = request.preferredLang
        )
        val systemText = buildString {
            append(PINNED_HEADER)
            append("CARE RULES FOR THIS RESULT:\n")
            rules.forEach { r -> append("- ").append(r).append('\n') }
            append("VERIFIED JSON:\n")
            append(json)
        }
        return PromptParts(
            systemText = systemText,
            promptJson = json,
            screenEvery = screenEvery(request.report),
            userText = USER_TURN_TEXT,
            audioWav = request.audioWav
        )
    }
}
