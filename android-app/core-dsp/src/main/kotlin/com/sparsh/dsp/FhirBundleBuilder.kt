package com.sparsh.dsp

import com.sparsh.dsp.model.ScreeningReport
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * FR-07: Minified FHIR R4 document Bundle + zlib/Base45 QR payload builder and verifier.
 */
object FhirBundleBuilder {
    const val LOCAL_CS = "https://sparsh.health/fhir/cs"
    const val QR_PREFIX = "SPARSH1:"

    private val UTC_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    private val DROP_ORDER = listOf("acoustic-masking", "romberg-ratio", "sway-path-velocity", "dns-symptoms")

    fun build(report: ScreeningReport, gender: String, dropOptional: Int = 0): String {
        val dropped = DROP_ORDER.take(dropOptional.coerceIn(0, DROP_ORDER.size)).toSet()
        val iso = UTC_FMT.format(Instant.ofEpochMilli(report.timestampMs))
        val uuidBase = if (report.sessionId.length >= 2) {
            report.sessionId.substring(0, report.sessionId.length - 2)
        } else {
            report.sessionId
        }
        fun urn(index1Based: Int): String = "urn:uuid:$uuidBase${index1Based.toString(16).padStart(2, '0')}"

        val obsEntries = mutableListOf<String>()
        val s = report.sensory

        fun addObs(codeSystem: String, code: String, body: String, codeText: String? = null) {
            if (code in dropped) return
            val textPart = if (codeText != null) ""","text":${CanonicalJson.escape(codeText)}""" else ""
            val res = """{"resourceType":"Observation","status":"final","code":{"coding":[{"system":"$codeSystem","code":"$code"}]$textPart},$body}"""
            obsEntries += res
        }

        // Sensory observations
        addObs(LOCAL_CS, "vpt-g", """"valueQuantity":{"value":${CanonicalJson.fixed(s.thresholdGrms, 4)},"unit":"g RMS","system":"http://unitsofmeasure.org","code":"[g]"},"bodySite":{"text":${CanonicalJson.escape(s.site.name)}}""")
        addObs(LOCAL_CS, "vpt-um", """"valueQuantity":{"value":${CanonicalJson.fixed(s.estimatedDisplacementUm, 2)},"unit":"um","system":"http://unitsofmeasure.org","code":"um"}""")
        addObs(LOCAL_CS, "vpt-db", """"valueQuantity":{"value":${CanonicalJson.fixed(s.isoDb, 1)},"unit":"dB","system":"http://unitsofmeasure.org","code":"dB"}""")
        addObs(
            LOCAL_CS,
            "vpt-veqv",
            """"valueQuantity":{"value":${CanonicalJson.fixed(s.provisionalVeqv, 1)},"unit":"V-eqv","system":"http://unitsofmeasure.org","code":"1"},"referenceRange":[{"low":{"value":${CanonicalJson.fixed(s.ci95LowVeqv, 1)}},"high":{"value":${CanonicalJson.fixed(s.ci95HighVeqv, 1)}},"text":"95% credible interval"}]""",
            codeText = "Provisional V-eqv index (unvalidated)"
        )
        addObs(LOCAL_CS, "catch-honesty", """"valueQuantity":{"value":${s.catchHonestyPct},"unit":"%","system":"http://unitsofmeasure.org","code":"%"}""")
        addObs(LOCAL_CS, "sensory-reliability", """"valueString":${CanonicalJson.escape(s.reliabilityGrade.name)}""")
        addObs(LOCAL_CS, "exam-posture", """"valueString":${CanonicalJson.escape(s.posture.name)}""")
        addObs(LOCAL_CS, "acoustic-masking", """"valueString":${CanonicalJson.escape(s.acousticMasking.name)}""")

        // Romberg observations
        report.romberg?.let { rb ->
            addObs(LOCAL_CS, "sway-a95", """"valueQuantity":{"value":${CanonicalJson.fixed(rb.ellipseArea95Deg2, 2)},"unit":"deg2","system":"http://unitsofmeasure.org","code":"deg2"}""")
            addObs(LOCAL_CS, "sway-path-velocity", """"valueQuantity":{"value":${CanonicalJson.fixed(rb.pathVelocityDegPerSec, 2)},"unit":"deg/s","system":"http://unitsofmeasure.org","code":"deg/s"}""")
            addObs(LOCAL_CS, "balance-stability", """"valueQuantity":{"value":${rb.balanceStabilityPct},"unit":"%","system":"http://unitsofmeasure.org","code":"%"}""")
            rb.rombergRatio?.let { rr ->
                addObs(LOCAL_CS, "romberg-ratio", """"valueQuantity":{"value":${CanonicalJson.fixed(rr, 2)},"unit":"1","system":"http://unitsofmeasure.org","code":"1"}""")
            }
        }

        // IDRS, DNS, Tier, Flags
        addObs(LOCAL_CS, "idrs", """"valueInteger":${report.idrsScore}""")
        val dnsCsv = DnsSymptomChecker.toCsv(report.dnsSymptoms)
        if (dnsCsv.isNotEmpty()) {
            addObs(LOCAL_CS, "dns-symptoms", """"valueString":${CanonicalJson.escape(dnsCsv)}""")
        }
        addObs(LOCAL_CS, "iwgdf-tier", """"valueString":${CanonicalJson.escape(report.iwgdfTier.name)}""")
        addObs(LOCAL_CS, "screening-flags", """"valueString":${CanonicalJson.escape(report.discordanceFlags.sorted().joinToString(","))}""")

        val obsRefs = (0 until obsEntries.size).joinToString(",") { idx ->
            """{"reference":"${urn(5 + idx)}"}"""
        }

        val composition = """{"resourceType":"Composition","status":"final","type":{"coding":[{"system":"http://snomed.info/sct","code":"721981007","display":"Diagnostic studies report"}]},"subject":{"reference":"${urn(2)}"},"date":"$iso","author":[{"reference":"${urn(3)}"}],"title":"Sparsh screening summary - not a clinical diagnosis","event":[{"code":[{"coding":[{"system":"http://hl7.org/fhir/sid/icd-10","code":"Z13.8"}]}]}],"section":[{"title":"Screening results","entry":[{"reference":"${urn(4)}"}]}]}"""
        val patient = """{"resourceType":"Patient","gender":${CanonicalJson.escape(gender)}}"""
        val device = """{"resourceType":"Device","deviceName":[{"name":"Sparsh 2.0.0","type":"model-name"}]}"""
        val diagReport = """{"resourceType":"DiagnosticReport","status":"final","code":{"coding":[{"system":"http://snomed.info/sct","code":"401191002","display":"Diabetic foot examination"}]},"subject":{"reference":"${urn(2)}"},"effectiveDateTime":"$iso","result":[$obsRefs],"conclusion":"Screening only - not a clinical diagnosis. Confirm with clinician ABI and 10 g monofilament."}"""

        val allEntries = mutableListOf<String>()
        allEntries += """{"fullUrl":"${urn(1)}","resource":$composition}"""
        allEntries += """{"fullUrl":"${urn(2)}","resource":$patient}"""
        allEntries += """{"fullUrl":"${urn(3)}","resource":$device}"""
        allEntries += """{"fullUrl":"${urn(4)}","resource":$diagReport}"""
        for (i in obsEntries.indices) {
            allEntries += """{"fullUrl":"${urn(5 + i)}","resource":${obsEntries[i]}}"""
        }

        return """{"resourceType":"Bundle","id":${CanonicalJson.escape(report.sessionId)},"identifier":{"system":"urn:sparsh:sha256:v1","value":${CanonicalJson.escape(report.sha256Checksum)}},"type":"document","timestamp":"$iso","entry":[${allEntries.joinToString(",")}]}"""
    }

    fun qrPayload(minifiedBundle: String): String {
        val compressed = zlibCompress(minifiedBundle.toByteArray(Charsets.UTF_8))
        return QR_PREFIX + Base45.encode(compressed)
    }

    fun decodeQrPayload(qrText: String): String {
        require(qrText.startsWith(QR_PREFIX)) { "Missing SPARSH1: prefix" }
        val compressed = Base45.decode(qrText.removePrefix(QR_PREFIX))
        return String(zlibDecompress(compressed), Charsets.UTF_8)
    }

    /** Rebuilds canonical numeric JSON directly from a decoded FHIR Bundle for SHA-256 verification. */
    fun canonicalPayloadFromBundle(bundleJson: String): String {
        val sid = Regex(""""resourceType":"Bundle","id":"([^"]+)"""").find(bundleJson)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Missing Bundle.id")
        val isoTs = Regex(""""type":"document","timestamp":"([^"]+)"""").find(bundleJson)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Missing Bundle.timestamp")
        val tsMs = Instant.parse(isoTs).toEpochMilli()

        val obsMap = mutableMapOf<String, String>()
        val parts = bundleJson.split("""{"resourceType":"Observation",""")
        for (i in 1 until parts.size) {
            val block = parts[i]
            val code = Regex(""""code":"([^"]+)"""").find(block)?.groupValues?.get(1) ?: continue
            obsMap[code] = block
        }

        fun numStr(code: String): String? = obsMap[code]?.let { b ->
            Regex(""""value(?:Quantity":\{"value|Integer)":(-?\d+(?:\.\d+)?)""").find(b)?.groupValues?.get(1)
        }
        fun strVal(code: String): String? = obsMap[code]?.let { b ->
            Regex(""""valueString":"([^"]*)"""").find(b)?.groupValues?.get(1)
        }

        val entries = mutableListOf<Pair<String, String>>()

        strVal("dns-symptoms")?.takeIf { it.isNotEmpty() }?.let { dnsCsv ->
            entries += "dns" to CanonicalJson.escape(dnsCsv)
        }

        val flagsRaw = strVal("screening-flags").orEmpty()
        val flagsList = if (flagsRaw.isEmpty()) emptyList() else flagsRaw.split(",").sorted()
        entries += "flags" to flagsList.joinToString(prefix = "[", postfix = "]", separator = ",") { CanonicalJson.escape(it) }
        entries += "idrs" to (numStr("idrs") ?: throw IllegalArgumentException("Missing idrs"))

        if ("sway-a95" in obsMap) {
            val rb = mutableListOf<Pair<String, String>>()
            numStr("sway-a95")?.let { rb += "a95" to it }
            numStr("romberg-ratio")?.let { rb += "rr" to it }
            numStr("balance-stability")?.let { rb += "stab" to it }
            numStr("sway-path-velocity")?.let { rb += "v" to it }
            entries += "rb" to CanonicalJson.formatObj(rb)
        }

        val vptBlock = obsMap["vpt-veqv"] ?: throw IllegalArgumentException("Missing vpt-veqv")
        val ciLow = Regex(""""low":\{"value":(-?\d+(?:\.\d+)?)\}""").find(vptBlock)?.groupValues?.get(1) ?: "0.0"
        val ciHigh = Regex(""""high":\{"value":(-?\d+(?:\.\d+)?)\}""").find(vptBlock)?.groupValues?.get(1) ?: "0.0"
        val site = Regex(""""bodySite":\{"text":"([^"]+)"\}""").find(obsMap["vpt-g"].orEmpty())?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Missing bodySite")

        val sens = listOf(
            "ch" to (numStr("catch-honesty") ?: "0"),
            "db" to (numStr("vpt-db") ?: "0.0"),
            "g" to (numStr("vpt-g") ?: "0.0000"),
            "hi" to ciHigh,
            "lo" to ciLow,
            "mask" to CanonicalJson.escape(strVal("acoustic-masking") ?: "UNMASKED_QUIET_ROOM"),
            "posture" to CanonicalJson.escape(strVal("exam-posture") ?: "FLOOR_REST_HOME"),
            "rel" to CanonicalJson.escape(strVal("sensory-reliability") ?: "INCOMPLETE"),
            "site" to CanonicalJson.escape(site),
            "um" to (numStr("vpt-um") ?: "0.00"),
            "veqv" to (numStr("vpt-veqv") ?: "0.0")
        )
        entries += "sens" to CanonicalJson.formatObj(sens)
        entries += "sid" to CanonicalJson.escape(sid)
        entries += "tier" to CanonicalJson.escape(strVal("iwgdf-tier") ?: "TIER_0_VERY_LOW")
        entries += "ts" to tsMs.toString()
        entries += "v" to "1"

        return CanonicalJson.formatObj(entries)
    }

    fun extractChecksumFromBundle(bundleJson: String): String? =
        Regex(""""system":"urn:sparsh:sha256:v1","value":"([0-9a-f]{64})"""").find(bundleJson)?.groupValues?.get(1)

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size / 4 + 64)
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            if (count > 0) out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun zlibDecompress(input: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(input)
        val out = ByteArrayOutputStream(input.size * 4)
        val buf = ByteArray(1024)
        while (!inflater.finished()) {
            val count = inflater.inflate(buf)
            if (count > 0) out.write(buf, 0, count) else break
        }
        inflater.end()
        return out.toByteArray()
    }
}
