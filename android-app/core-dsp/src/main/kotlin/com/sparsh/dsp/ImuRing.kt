package com.sparsh.dsp

/**
 * Zero-allocation seven-channel ring buffer for IMU samples (timestamp + 3-axis accel + 3-axis gyro).
 * Logical index 0 is the oldest retained sample, and logical index (size() - 1) is the newest.
 */
class ImuRing(capacityPow2: Int = 16384) {
    init {
        require(capacityPow2 > 0 && (capacityPow2 and (capacityPow2 - 1)) == 0) {
            "capacityPow2 must be a power of two"
        }
    }

    val capacity: Int = capacityPow2
    private val mask: Int = capacityPow2 - 1

    private val tNs = LongArray(capacityPow2)
    private val ax = FloatArray(capacityPow2)
    private val ay = FloatArray(capacityPow2)
    private val az = FloatArray(capacityPow2)
    private val gx = FloatArray(capacityPow2)
    private val gy = FloatArray(capacityPow2)
    private val gz = FloatArray(capacityPow2)

    @Volatile
    private var totalWritten: Long = 0L

    fun clear() {
        totalWritten = 0L
    }

    fun push(
        timestampNs: Long,
        axVal: Float,
        ayVal: Float,
        azVal: Float,
        gxVal: Float,
        gyVal: Float,
        gzVal: Float
    ) {
        val w = totalWritten
        val slot = (w.toInt()) and mask
        tNs[slot] = timestampNs
        ax[slot] = axVal
        ay[slot] = ayVal
        az[slot] = azVal
        gx[slot] = gxVal
        gy[slot] = gyVal
        gz[slot] = gzVal
        totalWritten = w + 1L
    }

    fun size(): Int {
        val w = totalWritten
        return if (w >= capacity.toLong()) capacity else w.toInt()
    }

    fun totalSamplesWritten(): Long = totalWritten

    fun latestSampleIndex(): Int = size() - 1

    private fun slotOf(logicalIndex: Int): Int {
        val w = totalWritten
        val count = if (w >= capacity.toLong()) capacity else w.toInt()
        val oldestSeq = w - count.toLong()
        return ((oldestSeq + logicalIndex.toLong()).toInt()) and mask
    }

    fun timestampAt(logicalIndex: Int): Long = tNs[slotOf(logicalIndex)]
    fun axAt(logicalIndex: Int): Float = ax[slotOf(logicalIndex)]
    fun ayAt(logicalIndex: Int): Float = ay[slotOf(logicalIndex)]
    fun azAt(logicalIndex: Int): Float = az[slotOf(logicalIndex)]
    fun gxAt(logicalIndex: Int): Float = gx[slotOf(logicalIndex)]
    fun gyAt(logicalIndex: Int): Float = gy[slotOf(logicalIndex)]
    fun gzAt(logicalIndex: Int): Float = gz[slotOf(logicalIndex)]

    /** Logical index of the first sample with timestamp >= targetNs, or -1 if none. Zero allocation. */
    fun indexAtOrAfter(targetNs: Long): Int {
        val n = size()
        if (n == 0) return -1
        if (timestampAt(n - 1) < targetNs) return -1
        var lo = 0
        var hi = n - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (timestampAt(mid) < targetNs) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return lo
    }

    fun copyTimestamps(start: Int, len: Int, out: LongArray) {
        var i = 0
        while (i < len) {
            out[i] = timestampAt(start + i)
            i++
        }
    }

    fun copyAccel(start: Int, len: Int, x: FloatArray, y: FloatArray, z: FloatArray) {
        var i = 0
        while (i < len) {
            val s = slotOf(start + i)
            x[i] = ax[s]
            y[i] = ay[s]
            z[i] = az[s]
            i++
        }
    }

    fun copyGyro(start: Int, len: Int, x: FloatArray, y: FloatArray, z: FloatArray) {
        var i = 0
        while (i < len) {
            val s = slotOf(start + i)
            x[i] = gx[s]
            y[i] = gy[s]
            z[i] = gz[s]
            i++
        }
    }
}

object PrimitiveSort {
    fun insertionSort(arr: LongArray, len: Int) {
        var i = 1
        while (i < len) {
            val key = arr[i]
            var j = i - 1
            while (j >= 0 && arr[j] > key) {
                arr[j + 1] = arr[j]
                j--
            }
            arr[j + 1] = key
            i++
        }
    }

    fun insertionSort(arr: DoubleArray, len: Int) {
        var i = 1
        while (i < len) {
            val key = arr[i]
            var j = i - 1
            while (j >= 0 && arr[j] > key) {
                arr[j + 1] = arr[j]
                j--
            }
            arr[j + 1] = key
            i++
        }
    }

    fun medianSorted(arr: LongArray, len: Int): Double {
        if (len <= 0) return 0.0
        val mid = len ushr 1
        return if ((len and 1) == 1) {
            arr[mid].toDouble()
        } else {
            0.5 * (arr[mid - 1].toDouble() + arr[mid].toDouble())
        }
    }

    fun percentileSorted(arr: LongArray, len: Int, q: Double): Double {
        if (len <= 0) return 0.0
        if (len == 1) return arr[0].toDouble()
        val pos = q * (len - 1)
        val lo = kotlin.math.floor(pos).toInt().coerceIn(0, len - 1)
        val hi = (lo + 1).coerceAtMost(len - 1)
        val frac = pos - lo
        return arr[lo].toDouble() * (1.0 - frac) + arr[hi].toDouble() * frac
    }

    fun percentileSorted(arr: DoubleArray, len: Int, q: Double): Double {
        if (len <= 0) return 0.0
        if (len == 1) return arr[0]
        val pos = q * (len - 1)
        val lo = kotlin.math.floor(pos).toInt().coerceIn(0, len - 1)
        val hi = (lo + 1).coerceAtMost(len - 1)
        val frac = pos - lo
        return arr[lo] * (1.0 - frac) + arr[hi] * frac
    }
}
