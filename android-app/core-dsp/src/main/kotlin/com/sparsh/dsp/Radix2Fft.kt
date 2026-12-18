package com.sparsh.dsp

import com.sparsh.dsp.model.ClinicalConstants
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place iterative Cooley-Tukey Radix-2 FFT with precomputed bit-reversal and twiddle tables.
 * Zero heap allocation during forward().
 */
class Radix2Fft(val n: Int) {
    init {
        require(n >= 2 && (n and (n - 1)) == 0) { "n must be a power of two >= 2" }
    }

    private val bits: Int = Integer.numberOfTrailingZeros(n)
    private val bitRev = IntArray(n)
    private val cosTable = DoubleArray(n ushr 1)
    private val sinTable = DoubleArray(n ushr 1)

    init {
        for (i in 0 until n) {
            var x = i
            var r = 0
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
            }
            bitRev[i] = r
        }
        val half = n ushr 1
        for (k in 0 until half) {
            val angle = -2.0 * PI * k / n
            cosTable[k] = cos(angle)
            sinTable[k] = sin(angle)
        }
    }

    fun forward(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until n) {
            val j = bitRev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val halfSize = size ushr 1
            val tableStep = n / size
            var i = 0
            while (i < n) {
                var k = 0
                var j = i
                val end = i + halfSize
                while (j < end) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val idx2 = j + halfSize
                    val tRe = re[idx2] * wr - im[idx2] * wi
                    val tIm = re[idx2] * wi + im[idx2] * wr
                    re[idx2] = re[j] - tRe
                    im[idx2] = im[j] - tIm
                    re[j] = re[j] + tRe
                    im[j] = im[j] + tIm
                    k += tableStep
                    j++
                }
                i += size
            }
            size = size shl 1
        }
    }
}

/**
 * Computes periodic-Hann-windowed 3-axis summed one-sided power spectrum and Parseval band energy in g^2.
 * Zero heap allocation per call.
 */
class BandEnergy(val n: Int = ClinicalConstants.FFT_N) {
    private val fft = Radix2Fft(n)
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)
    private val hann = DoubleArray(n)
    private var cachedLen: Int = -1
    private var cachedS2: Double = 0.0

    private fun ensureHann(len: Int): Double {
        if (len != cachedLen) {
            var s2 = 0.0
            val invLen = 2.0 * PI / len
            var i = 0
            while (i < len) {
                val w = 0.5 * (1.0 - cos(invLen * i))
                hann[i] = w
                s2 += w * w
                i++
            }
            cachedLen = len
            cachedS2 = s2
        }
        return cachedS2
    }

    /**
     * Writes 3-axis summed one-sided power P[0..n/2] of mean-removed, Hann-windowed data.
     * Returns S2 = sum(w[i]^2).
     */
    fun spectrum(x: FloatArray, y: FloatArray, z: FloatArray, len: Int, power: DoubleArray): Double {
        val clampedLen = if (len > n) n else len
        if (clampedLen <= 0) {
            val half = n ushr 1
            for (k in 0..half) power[k] = 0.0
            return 0.0
        }
        val s2 = ensureHann(clampedLen)
        val half = n ushr 1
        for (k in 0..half) power[k] = 0.0

        accumulateAxis(x, clampedLen, power)
        accumulateAxis(y, clampedLen, power)
        accumulateAxis(z, clampedLen, power)
        return s2
    }

    fun spectrum1D(x: FloatArray, len: Int, power: DoubleArray): Double {
        val clampedLen = if (len > n) n else len
        if (clampedLen <= 0) {
            val half = n ushr 1
            for (k in 0..half) power[k] = 0.0
            return 0.0
        }
        val s2 = ensureHann(clampedLen)
        val half = n ushr 1
        for (k in 0..half) power[k] = 0.0
        accumulateAxis(x, clampedLen, power)
        return s2
    }

    private fun accumulateAxis(src: FloatArray, len: Int, power: DoubleArray) {
        var mean = 0.0
        var i = 0
        while (i < len) {
            mean += src[i].toDouble()
            i++
        }
        mean /= len

        i = 0
        while (i < len) {
            re[i] = (src[i].toDouble() - mean) * hann[i]
            im[i] = 0.0
            i++
        }
        while (i < n) {
            re[i] = 0.0
            im[i] = 0.0
            i++
        }

        fft.forward(re, im)

        val half = n ushr 1
        var k = 0
        while (k <= half) {
            val r = re[k]
            val m = im[k]
            power[k] += r * r + m * m
            k++
        }
    }

    /** Band energy in g^2 over [max(kStar - half, kMin), min(kStar + half, n/2)]. */
    fun bandEnergyG2(power: DoubleArray, s2: Double, kStar: Int, halfBand: Int, kMin: Int): Double {
        if (s2 <= 0.0) return 0.0
        val half = n ushr 1
        val kLo = if (kStar - halfBand > kMin) kStar - halfBand else kMin
        val kHi = if (kStar + halfBand < half) kStar + halfBand else half
        if (kLo > kHi) return 0.0
        var acc = 0.0
        var k = kLo
        while (k <= kHi) {
            val ck = if (k == 0 || k == half) 1.0 else 2.0
            acc += ck * power[k]
            k++
        }
        val denom = n.toDouble() * s2 * ClinicalConstants.G0_MS2 * ClinicalConstants.G0_MS2
        return acc / denom
    }
}
