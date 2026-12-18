package com.sparsh.dsp

/**
 * Zero-allocation uniform-grid resamplers (linear and cubic Hermite with finite-difference tangents).
 */
object Resampler {
    fun linearResample(
        tNs: LongArray,
        values: FloatArray,
        count: Int,
        startNs: Long,
        stepNs: Double,
        out: FloatArray,
        outLen: Int
    ) {
        if (count <= 0 || outLen <= 0) return
        if (count == 1) {
            var i = 0
            while (i < outLen) {
                out[i] = values[0]
                i++
            }
            return
        }
        var srcIdx = 0
        var i = 0
        while (i < outLen) {
            val t = startNs.toDouble() + i * stepNs
            while (srcIdx + 1 < count - 1 && tNs[srcIdx + 1].toDouble() < t) {
                srcIdx++
            }
            val t0 = tNs[srcIdx].toDouble()
            val t1 = tNs[srcIdx + 1].toDouble()
            out[i] = when {
                t <= t0 -> values[srcIdx]
                t >= t1 -> values[srcIdx + 1]
                else -> {
                    val alpha = (t - t0) / (t1 - t0)
                    (values[srcIdx] * (1.0 - alpha) + values[srcIdx + 1] * alpha).toFloat()
                }
            }
            i++
        }
    }

    fun cubicHermiteResample(
        tNs: LongArray,
        values: FloatArray,
        count: Int,
        startNs: Long,
        stepNs: Double,
        out: DoubleArray,
        outLen: Int,
        tangentsScratch: DoubleArray
    ) {
        if (count <= 0 || outLen <= 0) return
        if (count == 1) {
            var i = 0
            while (i < outLen) {
                out[i] = values[0].toDouble()
                i++
            }
            return
        }
        val tBase = tNs[0]
        // Compute finite-difference tangents (per second)
        val dtFirst = ((tNs[1] - tNs[0]).toDouble() * 1e-9).coerceAtLeast(1e-9)
        tangentsScratch[0] = (values[1].toDouble() - values[0].toDouble()) / dtFirst
        var k = 1
        while (k < count - 1) {
            val dt0 = ((tNs[k] - tNs[k - 1]).toDouble() * 1e-9).coerceAtLeast(1e-9)
            val dt1 = ((tNs[k + 1] - tNs[k]).toDouble() * 1e-9).coerceAtLeast(1e-9)
            val s0 = (values[k].toDouble() - values[k - 1].toDouble()) / dt0
            val s1 = (values[k + 1].toDouble() - values[k].toDouble()) / dt1
            tangentsScratch[k] = 0.5 * (s0 + s1)
            k++
        }
        val dtLast = ((tNs[count - 1] - tNs[count - 2]).toDouble() * 1e-9).coerceAtLeast(1e-9)
        tangentsScratch[count - 1] = (values[count - 1].toDouble() - values[count - 2].toDouble()) / dtLast

        var srcIdx = 0
        var i = 0
        while (i < outLen) {
            val t = (startNs - tBase).toDouble() + i * stepNs
            while (srcIdx + 1 < count - 1 && (tNs[srcIdx + 1] - tBase).toDouble() < t) {
                srcIdx++
            }
            val t0 = (tNs[srcIdx] - tBase).toDouble()
            val t1 = (tNs[srcIdx + 1] - tBase).toDouble()
            out[i] = when {
                t <= t0 -> values[srcIdx].toDouble()
                t >= t1 -> values[srcIdx + 1].toDouble()
                else -> {
                    val hSec = (t1 - t0) * 1e-9
                    val u = (t - t0) / (t1 - t0)
                    val u2 = u * u
                    val u3 = u2 * u
                    val h00 = 2.0 * u3 - 3.0 * u2 + 1.0
                    val h10 = u3 - 2.0 * u2 + u
                    val h01 = -2.0 * u3 + 3.0 * u2
                    val h11 = u3 - u2
                    h00 * values[srcIdx].toDouble() +
                        h10 * hSec * tangentsScratch[srcIdx] +
                        h01 * values[srcIdx + 1].toDouble() +
                        h11 * hSec * tangentsScratch[srcIdx + 1]
                }
            }
            i++
        }
    }
}
