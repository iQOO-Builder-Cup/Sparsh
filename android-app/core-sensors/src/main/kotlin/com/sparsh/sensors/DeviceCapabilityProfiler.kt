package com.sparsh.sensors

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.audiofx.HapticGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class DeviceTier { FULL_STACK, CORE_SCREENER, ERM_UNSUPPORTED_GUARD }

data class DeviceCapabilities(
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
    val areEnvelopeEffectsSupported: Boolean,
    val supportsPathA110Hz: Boolean,
    val resonantFreqHz: Float,
    val foamMaxGs: Float,
    val foam110HzGs: Float,
    val imuAccelMaxHz: Float,
    val imuGyroMaxHz: Float,
    val totalRamGb: Float,
    val deviceTier: DeviceTier,
    val vibratorIds: IntArray = intArrayOf(),
    val hasFrequencyControl: Boolean = false,
    val qFactor: Float = Float.NaN,
    val isHapticPlaybackSupported: Boolean = false,
    val isHapticGeneratorAvailable: Boolean = false,
    val supportedPrimitives: List<String> = emptyList(),
    val supportsBasicEnvelope: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DeviceCapabilities) return false
        return hasVibrator == other.hasVibrator &&
            hasAmplitudeControl == other.hasAmplitudeControl &&
            areEnvelopeEffectsSupported == other.areEnvelopeEffectsSupported &&
            supportsPathA110Hz == other.supportsPathA110Hz &&
            resonantFreqHz == other.resonantFreqHz &&
            foamMaxGs == other.foamMaxGs &&
            foam110HzGs == other.foam110HzGs &&
            imuAccelMaxHz == other.imuAccelMaxHz &&
            imuGyroMaxHz == other.imuGyroMaxHz &&
            totalRamGb == other.totalRamGb &&
            deviceTier == other.deviceTier &&
            vibratorIds.contentEquals(other.vibratorIds) &&
            hasFrequencyControl == other.hasFrequencyControl &&
            qFactor == other.qFactor &&
            isHapticPlaybackSupported == other.isHapticPlaybackSupported &&
            isHapticGeneratorAvailable == other.isHapticGeneratorAvailable &&
            supportedPrimitives == other.supportedPrimitives &&
            supportsBasicEnvelope == other.supportsBasicEnvelope
    }

    override fun hashCode(): Int {
        var r = hasVibrator.hashCode()
        r = 31 * r + hasAmplitudeControl.hashCode()
        r = 31 * r + areEnvelopeEffectsSupported.hashCode()
        r = 31 * r + supportsPathA110Hz.hashCode()
        r = 31 * r + deviceTier.hashCode()
        r = 31 * r + vibratorIds.contentHashCode()
        r = 31 * r + hasFrequencyControl.hashCode()
        r = 31 * r + isHapticPlaybackSupported.hashCode()
        r = 31 * r + supportedPrimitives.hashCode()
        return r
    }
}

/**
 * Hardware capability profiler (FR-01 / Device Readiness).
 * Probes VibratorManager (all IDs), API 36+ FOAM/BasicEnvelope, AOSP amplitude,
 * Audio-Coupled Haptics, Composition primitives, IMU max rate, and RAM.
 */
object DeviceCapabilityProfiler {

    fun probe(context: Context): DeviceCapabilities {
        val vibMgr: VibratorManager? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)
        } else {
            null
        }
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            vibMgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        val vibIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && vibMgr != null) {
            runCatching { vibMgr.vibratorIds }.getOrDefault(intArrayOf())
        } else {
            intArrayOf()
        }

        val hasVib = vib?.hasVibrator() == true
        val hasAmp = vib?.hasAmplitudeControl() == true
        val resonant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && vib != null) {
            runCatching { vib.resonantFrequency }.getOrDefault(Float.NaN)
        } else {
            Float.NaN
        }
        val qFactor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && vib != null) {
            runCatching { vib.qFactor }.getOrDefault(Float.NaN)
        } else {
            Float.NaN
        }

        var envelopeSupported = false
        var hasFreqCtrl = false
        var foamMaxGs = Float.NaN
        var foam110Gs = Float.NaN
        var supports110 = false
        if (Build.VERSION.SDK_INT >= 36 && vib != null) {
            runCatching {
                envelopeSupported = vib.areEnvelopeEffectsSupported()
                val fp = vib.frequencyProfile
                if (fp != null) {
                    hasFreqCtrl = true
                    foamMaxGs = fp.maxOutputAccelerationGs
                    foam110Gs = fp.getOutputAccelerationGs(110f)
                    supports110 = foam110Gs.isFinite() && foam110Gs >= 0.8f
                }
            }
        }

        val hapticPlayback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { AudioManager.isHapticPlaybackSupported() }.getOrDefault(false)
        } else {
            false
        }
        val hapticGenAvail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { HapticGenerator.isAvailable() }.getOrDefault(false)
        } else {
            false
        }

        val primitives = probeSupportedPrimitives(vib)

        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER_UNCALIBRATED)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val accelHz = if (accel != null && accel.minDelay > 0) 1_000_000f / accel.minDelay else 0f
        val gyroHz = if (gyro != null && gyro.minDelay > 0) 1_000_000f / gyro.minDelay else 0f

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        val totalRamGb = if (am != null) {
            am.getMemoryInfo(mi)
            mi.totalMem / (1024f * 1024f * 1024f)
        } else {
            0f
        }

        val tier = when {
            !hasVib || (!hasAmp && !envelopeSupported) -> DeviceTier.ERM_UNSUPPORTED_GUARD
            totalRamGb in 0.1f..5.99f -> DeviceTier.CORE_SCREENER
            else -> DeviceTier.FULL_STACK
        }

        return DeviceCapabilities(
            hasVibrator = hasVib,
            hasAmplitudeControl = hasAmp,
            areEnvelopeEffectsSupported = envelopeSupported,
            supportsPathA110Hz = supports110,
            resonantFreqHz = resonant,
            foamMaxGs = foamMaxGs,
            foam110HzGs = foam110Gs,
            imuAccelMaxHz = accelHz,
            imuGyroMaxHz = gyroHz,
            totalRamGb = totalRamGb,
            deviceTier = tier,
            vibratorIds = vibIds,
            hasFrequencyControl = hasFreqCtrl,
            qFactor = qFactor,
            isHapticPlaybackSupported = hapticPlayback,
            isHapticGeneratorAvailable = hapticGenAvail,
            supportedPrimitives = primitives,
            supportsBasicEnvelope = envelopeSupported
        )
    }

    private fun probeSupportedPrimitives(vib: Vibrator?): List<String> {
        if (vib == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val pairs = mutableListOf(
            VibrationEffect.Composition.PRIMITIVE_CLICK to "CLICK",
            VibrationEffect.Composition.PRIMITIVE_TICK to "TICK",
            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE to "QUICK_RISE",
            VibrationEffect.Composition.PRIMITIVE_SLOW_RISE to "SLOW_RISE",
            VibrationEffect.Composition.PRIMITIVE_QUICK_FALL to "QUICK_FALL"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            pairs += VibrationEffect.Composition.PRIMITIVE_LOW_TICK to "LOW_TICK"
            pairs += VibrationEffect.Composition.PRIMITIVE_SPIN to "SPIN"
            pairs += VibrationEffect.Composition.PRIMITIVE_THUD to "THUD"
        }
        val ids = pairs.map { it.first }.toIntArray()
        val res = runCatching { vib.arePrimitivesSupported(*ids) }.getOrNull() ?: return emptyList()
        return pairs.indices.mapNotNull { i -> if (i < res.size && res[i]) pairs[i].second else null }
    }
}
