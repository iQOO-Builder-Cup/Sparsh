package com.sparsh.dsp

import com.sparsh.dsp.model.IdrsBand
import com.sparsh.dsp.model.PatientProfile

/**
 * FR-07: Verified MDRF Indian Diabetes Risk Score (Mohan et al., 0-100).
 * Pure questionnaire risk score — no sensor value contributes.
 */
object IdrsCalculator {
    fun agePoints(ageYears: Int): Int = when {
        ageYears < 35 -> 0
        ageYears <= 49 -> 20
        else -> 30
    }

    fun waistPoints(sex: String, waistCm: Float): Int = when (sex) {
        "M" -> when {
            waistCm < 90f -> 0
            waistCm < 100f -> 10
            else -> 20
        }
        "F" -> when {
            waistCm < 80f -> 0
            waistCm < 90f -> 10
            else -> 20
        }
        else -> throw IllegalArgumentException("sex must be 'M' or 'F', got '$sex'")
    }

    fun score(
        ageYears: Int,
        sex: String,
        waistCm: Float,
        activityLevel: Int,
        familyHistoryPts: Int
    ): Int {
        require(activityLevel == 0 || activityLevel == 10 || activityLevel == 20 || activityLevel == 30) {
            "activityLevel must be in {0, 10, 20, 30}, got $activityLevel"
        }
        require(familyHistoryPts == 0 || familyHistoryPts == 10 || familyHistoryPts == 20) {
            "familyHistoryPts must be in {0, 10, 20}, got $familyHistoryPts"
        }
        return agePoints(ageYears) + waistPoints(sex, waistCm) + activityLevel + familyHistoryPts
    }

    fun band(score: Int): IdrsBand = when {
        score < 30 -> IdrsBand.LOW
        score < 60 -> IdrsBand.MODERATE
        else -> IdrsBand.HIGH
    }

    fun inchesToCm(inches: Float): Float = inches * 2.54f
}

object ProfileValidator {
    fun validate(profile: PatientProfile): List<String> {
        val errors = mutableListOf<String>()
        val name = profile.displayName.trim()
        if (name.isEmpty() || name.length > 24) errors += "INVALID_NAME"
        if (profile.ageYears !in 18..120) errors += "INVALID_AGE"
        if (profile.sex != "M" && profile.sex != "F") errors += "INVALID_SEX"
        if (!profile.waistCm.isFinite() || profile.waistCm < 40f || profile.waistCm > 200f) errors += "INVALID_WAIST"
        if (profile.activityLevel !in setOf(0, 10, 20, 30)) errors += "INVALID_ACTIVITY"
        if (profile.familyHistoryPts !in setOf(0, 10, 20)) errors += "INVALID_FAMILY_HISTORY"
        if (profile.preferredLang != "en" && profile.preferredLang != "hi") errors += "INVALID_LANG"
        return errors
    }
}
