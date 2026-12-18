package com.sparsh.dsp

import com.sparsh.dsp.model.DnsSymptoms

/**
 * FR-05 / FR-06: 4-question Diabetic Neuropathy Symptom (DNS) active-symptom override predicates.
 */
object DnsSymptomChecker {
    fun hasAnyActiveSymptom(dns: DnsSymptoms): Boolean =
        dns.hasNumbness || dns.hasTingling || dns.hasBurningOrNightPain || dns.hasActiveFootSore

    fun activeSymptomCodes(dns: DnsSymptoms): List<String> = buildList {
        if (dns.hasNumbness) add("NUMBNESS")
        if (dns.hasTingling) add("TINGLING")
        if (dns.hasBurningOrNightPain) add("BURNING_NIGHT_PAIN")
        if (dns.hasActiveFootSore) add("ACTIVE_FOOT_SORE")
    }

    fun activeLabelsEn(dns: DnsSymptoms): List<String> = buildList {
        if (dns.hasNumbness) add("Foot numbness")
        if (dns.hasTingling) add("Tingling / pins-and-needles")
        if (dns.hasBurningOrNightPain) add("Burning / night pain")
        if (dns.hasActiveFootSore) add("Unhealed foot sore / blister")
    }

    fun activeLabelsHi(dns: DnsSymptoms): List<String> = buildList {
        if (dns.hasNumbness) add("पैर सुन्न होना")
        if (dns.hasTingling) add("झुनझुनी / सुई चुभन")
        if (dns.hasBurningOrNightPain) add("जलन / रात में दर्द")
        if (dns.hasActiveFootSore) add("न भरने वाला घाव / छाला")
    }

    fun toCsv(dns: DnsSymptoms): String = activeSymptomCodes(dns).joinToString(",")

    fun fromCsv(csv: String): DnsSymptoms {
        if (csv.isBlank()) return DnsSymptoms()
        val set = csv.split(",").map { it.trim() }.toSet()
        return DnsSymptoms(
            hasNumbness = "NUMBNESS" in set,
            hasTingling = "TINGLING" in set,
            hasBurningOrNightPain = "BURNING_NIGHT_PAIN" in set,
            hasActiveFootSore = "ACTIVE_FOOT_SORE" in set
        )
    }
}
