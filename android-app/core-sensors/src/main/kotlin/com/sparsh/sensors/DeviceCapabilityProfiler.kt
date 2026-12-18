package com.sparsh.sensors

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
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
    val deviceTier: DeviceTier
)

/**
 * Hardware capability profiler (FR-01 / Device Readiness).
 * Probes VibratorManager, API 36+ FOAM, IMU max rate, and RAM to select Path A/B & runtime tier.
 */
object DeviceCapabilityProfiler {

    fun probe(context: Context): DeviceCapabilities {
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        val hasVib = vib?.hasVibrator() == true
        val hasAmp = vib?.hasAmplitudeControl() == true
        val resonant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && vib != null) {
            runCatching { vib.resonantFrequency }.getOrDefault(Float.NaN)
        } else {
            Float.NaN
        }

        var envelopeSupported = false
        var foamMaxGs = Float.NaN
        var foam110Gs = Float.NaN
        var supports110 = false
        if (Build.VERSION.SDK_INT >= 36 && vib != null) {
            runCatching {
                envelopeSupported = vib.areEnvelopeEffectsSupported()
                if (envelopeSupported) {
                    val fp = vib.frequencyProfile
                    if (fp != null) {
                        foamMaxGs = fp.maxOutputAccelerationGs
                        foam110Gs = fp.getOutputAccelerationGs(110f)
                        supports110 = foam110Gs.isFinite() && foam110Gs >= 0.8f
                    }
                }
            }
        }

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
            !hasVib || !hasAmp -> DeviceTier.ERM_UNSUPPORTED_GUARD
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
            deviceTier = tier
        )
    }
}
