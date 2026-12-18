package com.sparsh.dsp

import com.sparsh.dsp.model.ScreeningReport
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * Deterministic numeric payload builder & SHA-256 tamper-detection helper (FR-07).
 * Locale-independent, ascending key order, zero PPG/Plantar fields.
 */
object CanonicalJson {
    fun fixed(value: Float, scale: Int): String = fixed(value.toDouble(), scale)

    fun fixed(value: Double, scale: Int): String {
        val factor = 10.0.pow(scale)
        val neg = value < 0.0
        val absScaled = floor(abs(value) * factor + 0.5).toLong()
        if (scale <= 0) {
            return if (neg && absScaled != 0L) "-$absScaled" else "$absScaled"
        }
        val digits = absScaled.toString().padStart(scale + 1, '0')
        val intPart = digits.substring(0, digits.length - scale)
        val fracPart = digits.substring(digits.length - scale)
        val sign = if (neg && absScaled != 0L) "-" else ""
        return "$sign$intPart.$fracPart"
    }

    fun escape(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun payload(report: ScreeningReport): String {
        val entries = mutableListOf<Pair<String, String>>()

        val dnsCsv = DnsSymptomChecker.toCsv(report.dnsSymptoms)
        if (dnsCsv.isNotEmpty()) {
            entries += "dns" to escape(dnsCsv)
        }

        val sortedFlags = report.discordanceFlags.sorted()
        val flagsJson = sortedFlags.joinToString(prefix = "[", postfix = "]", separator = ",") { escape(it) }
        entries += "flags" to flagsJson
        entries += "idrs" to report.idrsScore.toString()

        report.romberg?.let { rb ->
            val rbFields = mutableListOf(
                "a95" to fixed(rb.ellipseArea95Deg2, 2),
                "stab" to rb.balanceStabilityPct.toString(),
                "v" to fixed(rb.pathVelocityDegPerSec, 2)
            )
            rb.rombergRatio?.let { rr ->
                rbFields += "rr" to fixed(rr, 2)
            }
            entries += "rb" to formatObj(rbFields)
        }

        val s = report.sensory
        val sensFields = listOf(
            "ch" to s.catchHonestyPct.toString(),
            "db" to fixed(s.isoDb, 1),
            "g" to fixed(s.thresholdGrms, 4),
            "hi" to fixed(s.ci95HighVeqv, 1),
            "lo" to fixed(s.ci95LowVeqv, 1),
            "mask" to escape(s.acousticMasking.name),
            "posture" to escape(s.posture.name),
            "rel" to escape(s.reliabilityGrade.name),
            "site" to escape(s.site.name),
            "um" to fixed(s.estimatedDisplacementUm, 2),
            "veqv" to fixed(s.provisionalVeqv, 1)
        )
        entries += "sens" to formatObj(sensFields)
        entries += "sid" to escape(report.sessionId)
        entries += "tier" to escape(report.iwgdfTier.name)
        entries += "ts" to report.timestampMs.toString()
        entries += "v" to "1"

        return formatObj(entries)
    }

    internal fun formatObj(fields: List<Pair<String, String>>): String {
        val sorted = fields.sortedBy { it.first }
        val sb = StringBuilder()
        sb.append('{')
        for (i in sorted.indices) {
            if (i > 0) sb.append(',')
            sb.append('"').append(sorted[i].first).append("\":").append(sorted[i].second)
        }
        sb.append('}')
        return sb.toString()
    }
}

object Sha256 {
    private val HEX = "0123456789abcdef".toCharArray()

    fun hex(utf8: String): String = hex(utf8.toByteArray(Charsets.UTF_8))

    fun hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }
}

/** RFC 9285 Base45 encoding for QR alphanumeric mode (FR-07). */
object Base45 {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
    private val DEC_TABLE = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) this[ALPHABET[i].code] = i
    }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size * 3 + 1) / 2)
        var i = 0
        while (i < bytes.size) {
            if (i + 1 < bytes.size) {
                val n = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                val e = n / 2025
                val rem = n % 2025
                val d = rem / 45
                val c = rem % 45
                sb.append(ALPHABET[c]).append(ALPHABET[d]).append(ALPHABET[e])
                i += 2
            } else {
                val n = bytes[i].toInt() and 0xFF
                val d = n / 45
                val c = n % 45
                sb.append(ALPHABET[c]).append(ALPHABET[d])
                i++
            }
        }
        return sb.toString()
    }

    fun decode(text: String): ByteArray {
        val n = text.length
        require(n % 3 != 1) { "Invalid Base45 length: $n" }
        val out = java.io.ByteArrayOutputStream((n * 2) / 3)
        var i = 0
        while (i < n) {
            if (i + 2 < n) {
                val c = decodeChar(text[i])
                val d = decodeChar(text[i + 1])
                val e = decodeChar(text[i + 2])
                val v = c + 45 * d + 2025 * e
                require(v in 0..65535) { "Base45 overflow: $v" }
                out.write((v ushr 8) and 0xFF)
                out.write(v and 0xFF)
                i += 3
            } else {
                val c = decodeChar(text[i])
                val d = decodeChar(text[i + 1])
                val v = c + 45 * d
                require(v in 0..255) { "Base45 trailing overflow: $v" }
                out.write(v)
                i += 2
            }
        }
        return out.toByteArray()
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        require(code in 0..127 && DEC_TABLE[code] >= 0) { "Invalid Base45 character: '$ch'" }
        return DEC_TABLE[code]
    }
}
