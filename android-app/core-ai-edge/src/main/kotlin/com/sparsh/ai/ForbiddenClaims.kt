package com.sparsh.ai

/**
 * Compiled regex matching scripts/grep_forbidden_claims.sh (SAF-01 / validator V5).
 * Allowlisted in scripts/forbidden_claims_allowlist.txt.
 */
object ForbiddenClaims {
    val PATTERN = Regex(
        """(detects?|diagnos(es|ing))\s+(diabetes|neuropathy)|mg/dL|HbA1c[^.]{0,12}%|StO2|SpO2|°C""",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun containsForbiddenClaim(text: String): Boolean = PATTERN.containsMatchIn(text)
}
