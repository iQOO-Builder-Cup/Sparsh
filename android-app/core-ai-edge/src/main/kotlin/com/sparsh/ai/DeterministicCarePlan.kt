package com.sparsh.ai

import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.FusionCore
import com.sparsh.dsp.model.IwgdfScreeningTier

/**
 * FR-08 / FR-09 Deterministic Bilingual Care-Plan Templates.
 * Always rendered and stored BEFORE Phase B starts, and kept intact whenever the VLM
 * is missing, corrupt, short on RAM, thermally throttled, slow, or fails validation.
 * Every template passes CarePlanValidator (V1..V6) and SAF-01 by construction.
 */
object DeterministicCarePlan {

    private data class PairText(val en: String, val hi: String)

    private val FLAG_PRIORITY = listOf(
        ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW to PairText(
            en = "See a doctor promptly about your active foot symptoms, even if vibration feels normal.",
            hi = "कंपन सामान्य लगने पर भी सक्रिय लक्षणों के लिए जल्द अपने डॉक्टर को दिखाएँ।"
        ),
        ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK to PairText(
            en = "Confirm your foot sensitivity at a clinic biothesiometer and monofilament exam with a doctor.",
            hi = "क्लिनिक में डॉक्टर से बायोथिसियोमीटर और मोनोफिलामेंट द्वारा संवेदना की पुष्टि कराएँ।"
        ),
        ClinicalFusion.FLAG_HIGH_IDRS_UNDIAGNOSED to PairText(
            en = "Get a confirmatory HbA1c or fasting blood glucose test at a lab.",
            hi = "लैब में HbA1c या खाली पेट ब्लड ग्लूकोज़ की पुष्टि-जाँच कराएँ।"
        ),
        ClinicalFusion.FLAG_LOW_CATCH_HONESTY to PairText(
            en = "Repeat the vibration test in a quiet place and press YES only when you clearly feel it.",
            hi = "कंपन जाँच शांत जगह पर दोबारा करें और \"हाँ\" तभी दबाएँ जब कंपन साफ़ महसूस हो।"
        ),
        ClinicalFusion.FLAG_BALANCE_WITHOUT_SENSORY_LOSS to PairText(
            en = "Make your home safer against falls: good lighting, no loose rugs, use handrails.",
            hi = "घर को गिरने से सुरक्षित बनाएँ: अच्छी रोशनी रखें, ढीले कालीन हटाएँ, रेलिंग पकड़ें।"
        ),
        ClinicalFusion.FLAG_PROGRESSIVE_DRIFT to PairText(
            en = "Show the trend chart in this report to your doctor at your next visit.",
            hi = "अगली मुलाक़ात में इस रिपोर्ट का ट्रेंड चार्ट अपने डॉक्टर को दिखाएँ।"
        )
    )

    private val COMMON_A = PairText(
        en = "Check both feet every day, including between the toes.",
        hi = "रोज़ दोनों पैरों को, उँगलियों के बीच भी, ध्यान से देखें।"
    )

    private val COMMON_B = PairText(
        en = "Never walk barefoot; wear well-fitting closed shoes with clean socks.",
        hi = "कभी नंगे पैर न चलें; सही नाप के बंद जूते और साफ़ मोज़े पहनें।"
    )

    fun render(core: FusionCore, borderlineSensory: Boolean): CarePlanText =
        render(core.iwgdfTier, core.discordanceFlags, borderlineSensory)

    fun render(
        tier: IwgdfScreeningTier,
        flags: List<String>,
        borderlineSensory: Boolean
    ): CarePlanText {
        val bullets = buildList {
            val firstFlag = FLAG_PRIORITY.firstOrNull { (k, _) -> k in flags }?.second
            if (firstFlag != null) add(firstFlag)
            add(tierBullet(tier, borderlineSensory))
            add(COMMON_A)
            add(COMMON_B)
        }.take(3)

        val summary = summaryFor(tier, flags)
        val enText = buildString {
            for (b in bullets) append("- ").append(b.en).append('\n')
            append(summary.en)
        }
        val hiText = buildString {
            for (b in bullets) append("- ").append(b.hi).append('\n')
            append(summary.hi)
        }
        return CarePlanText(
            en = enText,
            hi = hiText,
            source = "DETERMINISTIC_TEMPLATE"
        )
    }

    private fun tierBullet(tier: IwgdfScreeningTier, borderlineSensory: Boolean): PairText = when (tier) {
        IwgdfScreeningTier.TIER_0_VERY_LOW -> if (borderlineSensory) {
            PairText(
                en = "Repeat this screening in 6 months and keep your regular doctor visits.",
                hi = "6 महीने में यह जाँच दोबारा करें और डॉक्टर से नियमित मिलते रहें।"
            )
        } else {
            PairText(
                en = "Repeat this screening in 12 months and keep your regular doctor visits.",
                hi = "12 महीने में यह जाँच दोबारा करें और डॉक्टर से नियमित मिलते रहें।"
            )
        }
        IwgdfScreeningTier.TIER_1_LOW -> PairText(
            en = "Repeat this screening in 6 to 12 months and show this report to your doctor.",
            hi = "6 से 12 महीने में यह जाँच दोबारा करें और यह रिपोर्ट अपने डॉक्टर को दिखाएँ।"
        )
        IwgdfScreeningTier.TIER_2_MODERATE -> PairText(
            en = "Book a full foot examination with your doctor in the next few weeks.",
            hi = "अगले कुछ हफ़्तों में डॉक्टर से पैरों की पूरी जाँच कराएँ।"
        )
        IwgdfScreeningTier.TIER_3_HIGH -> PairText(
            en = "See your doctor soon for a full foot examination and ask about protective footwear.",
            hi = "जल्द ही डॉक्टर से पैरों की पूरी जाँच कराएँ और सुरक्षा वाले जूतों के बारे में पूछें।"
        )
    }

    private fun summaryFor(tier: IwgdfScreeningTier, flags: List<String>): PairText {
        if (ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW in flags ||
            ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK in flags
        ) {
            return PairText(
                en = "Please review these findings with your doctor soon — timely foot care protects you.",
                hi = "कृपया ये नतीजे जल्द अपने डॉक्टर को दिखाएँ — समय पर देखभाल आपके पैरों की रक्षा करती है।"
            )
        }
        return when (tier) {
            IwgdfScreeningTier.TIER_0_VERY_LOW -> PairText(
                en = "Your screening looks reassuring today; daily foot care keeps it that way.",
                hi = "आज की जाँच संतोषजनक है; रोज़ पैरों की देखभाल से इसे ऐसा ही बनाए रखें।"
            )
            IwgdfScreeningTier.TIER_1_LOW -> PairText(
                en = "A small change was noticed; simple daily care and timely check-ups can protect your feet.",
                hi = "थोड़ा बदलाव दिखा है; रोज़ की देखभाल और समय पर जाँच से आपके पैर सुरक्षित रह सकते हैं।"
            )
            IwgdfScreeningTier.TIER_2_MODERATE -> PairText(
                en = "Your feet need closer attention now; a doctor's examination is the right next step.",
                hi = "अब आपके पैरों को ज़्यादा ध्यान की ज़रूरत है; डॉक्टर से जाँच कराना सही अगला कदम है।"
            )
            IwgdfScreeningTier.TIER_3_HIGH -> PairText(
                en = "Your feet are at higher risk; please see your doctor soon — early care prevents serious problems.",
                hi = "आपके पैरों को ज़्यादा जोखिम है; कृपया जल्द डॉक्टर से मिलें — समय पर देखभाल से गंभीर समस्या रोकी जा सकती है।"
            )
        }
    }

    fun englishLines(plan: CarePlanText): List<String> =
        plan.en.lines().map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ") }.filter { it.isNotEmpty() }

    fun hindiLines(plan: CarePlanText): List<String> =
        plan.hi.lines().map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ") }.filter { it.isNotEmpty() }
}
