package com.sparsh.ai

import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.IwgdfScreeningTier

data class ParsedSection(
    val bullets: List<String>,
    val summary: String,
    val formatted: String
)

data class ParsedPlan(
    val english: ParsedSection,
    val hindi: ParsedSection?,
    val truncatedHindi: Boolean = false
)

sealed interface ValidationResult {
    data class Valid(val plan: CarePlanText) : ValidationResult
    data class Rejected(val code: String, val reason: String) : ValidationResult
}

/**
 * FR-08 Output Parser (V6 script & length guards).
 */
object CarePlanParser {

    private val SECTION_REGEX = Regex("""(?s)\[ENGLISH\](.*?)\[HINDI\](.*)""")
    private val EN_ONLY_REGEX = Regex("""(?s)\[ENGLISH\](.*)""")
    private val BULLET_PREFIX = Regex("""^\s*(?:[-*•]|[1-9][.)])\s+""")

    fun parse(raw: String, finishReason: String): ParsedPlan? {
        val fullMatch = SECTION_REGEX.find(raw)
        if (fullMatch != null) {
            val enRaw = fullMatch.groupValues[1].trim()
            val hiRaw = fullMatch.groupValues[2].trim()
            val en = parseSection(enRaw, isHindi = false) ?: return null
            val hi = parseSection(hiRaw, isHindi = true)
            if (hi != null) {
                return ParsedPlan(english = en, hindi = hi, truncatedHindi = false)
            }
            if (finishReason.equals("max_tokens", ignoreCase = true)) {
                return ParsedPlan(english = en, hindi = null, truncatedHindi = true)
            }
            return null
        }

        if (finishReason.equals("max_tokens", ignoreCase = true)) {
            val enMatch = EN_ONLY_REGEX.find(raw) ?: return null
            val en = parseSection(enMatch.groupValues[1].trim(), isHindi = false) ?: return null
            return ParsedPlan(english = en, hindi = null, truncatedHindi = true)
        }
        return null
    }

    private fun parseSection(text: String, isHindi: Boolean): ParsedSection? {
        if (text.isEmpty() || text.length > 600) return null
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val bullets = ArrayList<String>(3)
        var summary: String? = null
        for (line in lines) {
            if (BULLET_PREFIX.containsMatchIn(line)) {
                if (bullets.size < 3) {
                    val cleaned = BULLET_PREFIX.replaceFirst(line, "").trim()
                    if (cleaned.isNotEmpty()) bullets.add(cleaned)
                }
            } else if (bullets.size >= 3 && summary == null) {
                summary = line
                break
            }
        }
        if (bullets.size != 3 || summary.isNullOrBlank()) return null

        val formatted = buildString {
            for (b in bullets) append("- ").append(b).append('\n')
            append(summary)
        }
        if (formatted.length > 600) return null

        if (!passesScriptRatio(formatted, isHindi)) return null
        return ParsedSection(bullets = bullets, summary = summary, formatted = formatted)
    }

    private fun passesScriptRatio(text: String, isHindi: Boolean): Boolean {
        var totalLetters = 0
        var devanagari = 0
        var latin = 0
        for (ch in text) {
            if (ch in '\u0900'..'\u097F') {
                if (ch !in '\u0966'..'\u096F') {
                    devanagari++
                    totalLetters++
                }
            } else if (ch in 'A'..'Z' || ch in 'a'..'z') {
                latin++
                totalLetters++
            } else if (Character.isLetter(ch)) {
                totalLetters++
            }
        }
        if (totalLetters == 0) return false
        return if (isHindi) {
            devanagari.toFloat() / totalLetters >= 0.60f
        } else {
            latin.toFloat() / totalLetters >= 0.90f
        }
    }
}

/**
 * FR-08 Clinical Safety Output Validator (V1..V6).
 */
object CarePlanValidator {

    private val DRUG_REGEX = Regex(
        """(?i)\b(metformin|insulin|glimepiride|gliclazide|sitagliptin|pregabalin|gabapentin|amoxicillin|antibiotics?)\b|मेटफॉर्मिन|इंसुलिन|एंटीबायोटिक"""
    )
    private val DOSE_REGEX = Regex(
        """(?i)\b\d+(?:\.\d+)?\s?(?:mg|mcg|ml|units?|iu)\b|\d+(?:\.\d+)?\s?मिलीग्राम"""
    )
    private val DIAGNOSIS_REGEX = Regex(
        """(?i)you\s+(?:have|are\s+suffering\s+from)\b[^.\n]{0,40}\b(?:diabetes|neuropathy|infection|ulcer)\b|\bdiagnos(?:ed|is)\b|आपको\s+(?:मधुमेह|डायबिटीज़|न्यूरोपैथी|संक्रमण)\s+है"""
    )
    private val REASSURANCE_REGEX = Regex(
        """(?i)\b(?:no\s+risk|nothing\s+to\s+worry|you\s+are\s+fine)\b|कोई\s+खतरा\s+नहीं|चिंता\s+की\s+कोई\s+बात\s+नहीं"""
    )
    private val EN_DOCTOR_REGEX = Regex("""(?i)\bdoctor\b""")
    private val NUMBER_REGEX = Regex("""\d+(?:\.\d+)?""")

    fun validate(
        plan: ParsedPlan,
        promptJson: String,
        screenEvery: String,
        tier: IwgdfScreeningTier,
        fallbackTemplate: CarePlanText,
        flags: List<String> = emptyList()
    ): ValidationResult {
        val enText = plan.english.formatted
        val hiText = plan.hindi?.formatted ?: fallbackTemplate.hi
        val combined = "$enText\n$hiText"
        val normalizedCombined = normalizeDevanagariDigits(combined)

        if (DRUG_REGEX.containsMatchIn(normalizedCombined) || DOSE_REGEX.containsMatchIn(normalizedCombined)) {
            return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V1", "Medicine or dosage mentioned")
        }

        val allowedNumbers = extractAllowedNumbers(promptJson, screenEvery)
        val outputNumbers = extractOutputNumbers(plan.english.bullets, plan.english.summary) +
            if (plan.hindi != null) extractOutputNumbers(plan.hindi.bullets, plan.hindi.summary) else emptyList()
        for (num in outputNumbers) {
            if (num !in allowedNumbers) {
                return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V2", "Ungrounded number: $num")
            }
        }

        val v3Text = combined
            .replace(Regex("""(?i)not\s+a\s+(?:clinical\s+)?diagnosis"""), "")
            .replace("निदान नहीं", "")
        if (DIAGNOSIS_REGEX.containsMatchIn(v3Text)) {
            return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V3", "Diagnostic claim found")
        }

        val hasOverrideFlag = ClinicalFusion.FLAG_SYMPTOM_OVERRIDE_REVIEW in flags ||
            ClinicalFusion.FLAG_OVER_CEILING_ELEVATED_RISK in flags
        val isTier2Plus = tier == IwgdfScreeningTier.TIER_2_MODERATE ||
            tier == IwgdfScreeningTier.TIER_3_HIGH ||
            hasOverrideFlag
        if (isTier2Plus && REASSURANCE_REGEX.containsMatchIn(combined)) {
            return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V4", "Reassurance contradicts elevated tier or override flag")
        }
        val requiresDoctor = tier == IwgdfScreeningTier.TIER_3_HIGH || hasOverrideFlag
        if (requiresDoctor) {
            val hasEnDoc = EN_DOCTOR_REGEX.containsMatchIn(enText)
            val hasHiDoc = hiText.contains("डॉक्टर")
            if (!hasEnDoc || !hasHiDoc) {
                return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V4", "Missing doctor referral for high risk or override")
            }
        }

        if (ForbiddenClaims.containsForbiddenClaim(combined)) {
            return ValidationResult.Rejected("VLM_OUTPUT_REJECTED_V5", "Forbidden clinical claim")
        }

        return ValidationResult.Valid(
            CarePlanText(
                en = enText,
                hi = hiText,
                source = "GEMMA_3N_E2B"
            )
        )
    }

    fun normalizeDevanagariDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch in '\u0966'..'\u096F') {
                sb.append(('0'.code + (ch.code - '\u0966'.code)).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun extractAllowedNumbers(promptJson: String, screenEvery: String): Set<String> {
        val out = HashSet<String>()
        val sources = "$promptJson $screenEvery"
        for (m in NUMBER_REGEX.findAll(sources)) {
            val raw = m.value
            out.add(raw)
            raw.toDoubleOrNull()?.let { d ->
                if (d == d.toLong().toDouble()) out.add(d.toLong().toString())
            }
        }
        return out
    }

    private fun extractOutputNumbers(bullets: List<String>, summary: String): List<String> {
        val out = ArrayList<String>()
        val allLines = bullets + summary
        for (line in allLines) {
            val cleaned = normalizeDevanagariDigits(line).replace(Regex("""(?i)HbA1c"""), "HbAc")
            for (m in NUMBER_REGEX.findAll(cleaned)) {
                out.add(m.value)
            }
        }
        return out
    }
}
