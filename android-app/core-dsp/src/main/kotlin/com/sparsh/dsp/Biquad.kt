package com.sparsh.dsp

/**
 * Direct Form II Transposed Biquad filter. Zero allocation on step() and filter().
 */
class Biquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double
) {
    private var z1: Double = 0.0
    private var z2: Double = 0.0

    fun reset(initialValue: Double = 0.0) {
        if (initialValue == 0.0) {
            z1 = 0.0
            z2 = 0.0
        } else {
            val denom = 1.0 + a1 + a2
            val dcGain = if (kotlin.math.abs(denom) > 1e-12) (b0 + b1 + b2) / denom else 0.0
            val y0 = dcGain * initialValue
            z2 = b2 * initialValue - a2 * y0
            z1 = b1 * initialValue - a1 * y0 + z2
        }
    }

    fun step(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun filterForward(src: DoubleArray, dst: DoubleArray, len: Int, initSteady: Boolean = false) {
        if (len <= 0) return
        reset(if (initSteady) src[0] else 0.0)
        var i = 0
        while (i < len) {
            dst[i] = step(src[i])
            i++
        }
    }

    fun filterZeroPhase(data: DoubleArray, scratch: DoubleArray, len: Int) {
        if (len <= 1) return
        reset(data[0])
        var i = 0
        while (i < len) {
            scratch[i] = step(data[i])
            i++
        }
        reset(scratch[len - 1])
        i = len - 1
        while (i >= 0) {
            data[i] = step(scratch[i])
            i--
        }
    }

    companion object {
        const val BUTTERWORTH_Q: Double = 0.7071067811865476

        fun rbjHighPass(cutoffHz: Double, fsHz: Double, q: Double = BUTTERWORTH_Q): Biquad {
            val w0 = 2.0 * kotlin.math.PI * cutoffHz / fsHz
            val c = kotlin.math.cos(w0)
            val alpha = kotlin.math.sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            val b0 = ((1.0 + c) * 0.5) / a0
            val b1 = (-(1.0 + c)) / a0
            val b2 = ((1.0 + c) * 0.5) / a0
            val a1 = (-2.0 * c) / a0
            val a2 = (1.0 - alpha) / a0
            return Biquad(b0, b1, b2, a1, a2)
        }

        fun rbjLowPass(cutoffHz: Double, fsHz: Double, q: Double = BUTTERWORTH_Q): Biquad {
            val w0 = 2.0 * kotlin.math.PI * cutoffHz / fsHz
            val c = kotlin.math.cos(w0)
            val alpha = kotlin.math.sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            val b0 = ((1.0 - c) * 0.5) / a0
            val b1 = (1.0 - c) / a0
            val b2 = ((1.0 - c) * 0.5) / a0
            val a1 = (-2.0 * c) / a0
            val a2 = (1.0 - alpha) / a0
            return Biquad(b0, b1, b2, a1, a2)
        }

        /** FR-04 Romberg 2nd-order Butterworth 5 Hz low-pass at 50 Hz. */
        fun rombergLowPass5HzAt50Hz(): Biquad = Biquad(
            b0 = 0.06745527,
            b1 = 0.13491055,
            b2 = 0.06745527,
            a1 = -1.1429805,
            a2 = 0.4128016
        )
    }
}
