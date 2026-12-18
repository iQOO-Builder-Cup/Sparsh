package com.sparsh.dsp

import com.sparsh.dsp.model.ExamSite

/** Deterministic SplitMix64 generator for reproducible sham schedules. */
class SplitMix64(private var state: Long) {
    fun nextLong(): Long {
        state += -7046029254386353131L // 0x9E3779B97F4A7C15
        var z = state
        z = (z xor (z ushr 30)) * -4658895280553007687L // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -7723592293110705685L // 0x94D049BB133111EB
        return z xor (z ushr 31)
    }

    fun nextInt(minInclusive: Int, maxInclusive: Int): Int {
        val span = maxInclusive - minInclusive + 1
        val raw = (nextLong() ushr 1) % span.toLong()
        return minInclusive + raw.toInt()
    }
}

/** FR-03: Hidden 0% sham catch-trial scheduler (3 shams for hallux, 2 for demo). */
class ShamScheduler(site: ExamSite, seed: Long) {
    val positions: IntArray

    init {
        val rng = SplitMix64(seed)
        positions = if (site == ExamSite.FINGERTIP_DEMO) {
            val p1 = rng.nextInt(3, 4)
            val p2 = rng.nextInt(6, 8)
            intArrayOf(p1, p2)
        } else {
            val p1 = rng.nextInt(3, 5)
            val p2 = rng.nextInt(7, 10)
            var p3 = rng.nextInt(11, 14)
            if (p3 == p2 + 1) {
                p3 = rng.nextInt(p2 + 2, 14)
            }
            intArrayOf(p1, p2, p3)
        }
    }

    fun isSham(presentation1Based: Int): Boolean {
        for (p in positions) {
            if (p == presentation1Based) return true
        }
        return false
    }
}
