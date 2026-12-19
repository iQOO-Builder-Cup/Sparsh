package com.sparsh.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.sparsh.dsp.ImuRing
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.TelemetrySink
import kotlin.math.abs

enum class ImuRate { FASTEST, PERIOD_5000_US, GAME }

data class ImuStreamInfo(
    val grantedRate: ImuRate,
    val accelMaxHz: Float,
    val gyroMaxHz: Float,
    val highRateDenied: Boolean
)

interface ImuSource {
    val ring: ImuRing
    fun start(): Outcome<ImuStreamInfo>
    fun stop()
    fun lastAccelTimestampNs(): Long
}

/**
 * FR-01/FR-02/FR-04 high-rate 6-axis IMU source with zero-allocation onSensorChanged() hot path,
 * preferring TYPE_ACCELEROMETER_UNCALIBRATED, rate fallback ladder, and clock-offset normalization.
 */
class RealImuSource(
    context: Context,
    private val telemetry: TelemetrySink
) : ImuSource {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    override val ring: ImuRing = ImuRing(32768)

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    @Volatile private var lastGx = 0f
    @Volatile private var lastGy = 0f
    @Volatile private var lastGz = 0f
    @Volatile private var lastAccelNs = 0L
    @Volatile private var clockOffsetNs = 0L
    @Volatile private var offsetCalibrated = false
    @Volatile private var lastTsEmitted = 0L
    private var staleOffsetSamples = 0
    private var firstLargeDiffNs = 0L

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.sensor.type == Sensor.TYPE_GYROSCOPE) {
                lastGx = e.values[0]
                lastGy = e.values[1]
                lastGz = e.values[2]
            } else {
                // Lock clock offset conservatively so a single stale cached HAL event (>1s old)
                // cannot shift every subsequent ring timestamp, while still supporting OEMs whose
                // sensor clock runs on a different epoch (3 consistent large-offset samples).
                if (!offsetCalibrated) {
                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    val diff = e.timestamp - nowNs
                    if (abs(diff) <= 1_000_000_000L) {
                        clockOffsetNs = 0L
                        offsetCalibrated = true
                    } else {
                        if (staleOffsetSamples == 0) {
                            firstLargeDiffNs = diff
                            staleOffsetSamples = 1
                            return
                        } else if (abs(diff - firstLargeDiffNs) < 500_000_000L) {
                            staleOffsetSamples++
                            if (staleOffsetSamples >= 3) {
                                clockOffsetNs = diff
                                offsetCalibrated = true
                            } else {
                                return
                            }
                        } else {
                            firstLargeDiffNs = diff
                            staleOffsetSamples = 1
                            return
                        }
                    }
                }
                val rawTs = e.timestamp - clockOffsetNs
                val ts = if (rawTs <= lastTsEmitted) lastTsEmitted + 1L else rawTs
                lastTsEmitted = ts
                ring.push(ts, e.values[0], e.values[1], e.values[2], lastGx, lastGy, lastGz)
                lastAccelNs = ts
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    override fun start(): Outcome<ImuStreamInfo> {
        stop()
        ring.clear()
        lastGx = 0f
        lastGy = 0f
        lastGz = 0f
        offsetCalibrated = false
        staleOffsetSamples = 0
        firstLargeDiffNs = 0L
        clockOffsetNs = 0L
        lastTsEmitted = 0L
        lastAccelNs = 0L

        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER_UNCALIBRATED)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return Outcome.Unavailable("IMU_NO_EVENTS", "No accelerometer sensor")
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        val ht = HandlerThread("sparsh-sensor").apply { start() }
        handlerThread = ht
        val h = Handler(ht.looper)
        handler = h

        val accelMaxHz = if (accel.minDelay > 0) 1_000_000f / accel.minDelay else 0f
        val gyroMaxHz = if (gyro != null && gyro.minDelay > 0) 1_000_000f / gyro.minDelay else 0f

        var granted: ImuRate
        var highRateDenied = false
        try {
            val ok = sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_FASTEST, 0, h)
            if (gyro != null) sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_FASTEST, 0, h)
            if (!ok) throw SecurityException("FASTEST registration failed")
            granted = ImuRate.FASTEST
        } catch (_: SecurityException) {
            highRateDenied = true
            sensorManager.unregisterListener(listener)
            try {
                val ok = sensorManager.registerListener(listener, accel, 5000, 0, h)
                if (gyro != null) sensorManager.registerListener(listener, gyro, 5000, 0, h)
                if (!ok) throw SecurityException("5000us failed")
                granted = ImuRate.PERIOD_5000_US
            } catch (_: SecurityException) {
                sensorManager.unregisterListener(listener)
                sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME, 0, h)
                if (gyro != null) sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME, 0, h)
                granted = ImuRate.GAME
            }
        }

        if (highRateDenied) {
            telemetry.update { it.copy(imuWarning = "IMU limited to ≤ 200 Hz", lastEventCode = "IMU_RATE_LIMITED") }
        }
        return Outcome.Ok(ImuStreamInfo(granted, accelMaxHz, gyroMaxHz, highRateDenied))
    }

    override fun stop() {
        try {
            sensorManager.unregisterListener(listener)
        } catch (_: Throwable) {
        }
        lastGx = 0f
        lastGy = 0f
        lastGz = 0f
        val ht = handlerThread
        ht?.quitSafely()
        if (ht != null && ht !== Thread.currentThread()) {
            try {
                ht.join(200L)
            } catch (_: InterruptedException) {
            }
        }
        handlerThread = null
        handler = null
    }

    override fun lastAccelTimestampNs(): Long = lastAccelNs
}
