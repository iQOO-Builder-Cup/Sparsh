package com.sparsh.vision

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.TonemapCurve
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ln
import kotlin.math.max

data class FramingStatus(
    val sharpness: Float = 0f,
    val meanLuma: Float = 0f,
    val sharpAndLit: Boolean = false,
    val readyForCapture: Boolean = false,
    val linearTonemapSupported: Boolean = false
)

data class FlashPairCapture(
    val flashOnRgb: FloatArray, // [side * side * 3] in [0, 1]
    val flashOffRgb: FloatArray?, // null if single-frame fallback
    val side: Int,
    val flashAmbientSubtracted: Boolean,
    val isLinearTonemap: Boolean
)

/**
 * FR-06 Camera2 Plantar Vision controller: 960x720 preview SurfaceTexture + analysis ImageReader,
 * 3x3 Laplacian sharpness & luma gate, AE/AWB lock, and <= 60ms Flash-On/Flash-Off burst.
 */
class PlantarCameraController(
    private val context: Context,
    private val telemetry: TelemetrySink
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val closed = AtomicBoolean(false)

    private val _framing = MutableStateFlow(FramingStatus())
    val framing: StateFlow<FramingStatus> = _framing

    private var camThread: HandlerThread? = null
    private var camHandler: Handler? = null
    private var cameraId: String? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var analysisReader: ImageReader? = null
    private var closedDeferred: CompletableDeferred<Unit>? = null

    @Volatile private var linearTonemapSupported = false
    @Volatile private var aeAwbLocked = false
    @Volatile private var torchEnabled = false
    @Volatile private var consecutiveGoodFrames = 0
    @Volatile private var latestCenterPatchIndex: Float = 0.44f
    @Volatile private var pendingBurst: CompletableDeferred<FlashPairCapture>? = null
    @Volatile private var burstOffFrame: Pair<Long, FloatArray>? = null
    @Volatile private var burstOnFrame: Pair<Long, FloatArray>? = null
    @Volatile private var lastFlashState: Int = CaptureResult.FLASH_STATE_READY

    fun latestBaselineIndex(): Float = latestCenterPatchIndex

    @SuppressLint("MissingPermission")
    suspend fun open(surfaceTexture: SurfaceTexture): Outcome<Unit> {
        closed.set(false)
        aeAwbLocked = false
        consecutiveGoodFrames = 0
        val backId = findBackCamera() ?: return Outcome.Unavailable("CAMERA_OPEN_FAILED")
        cameraId = backId
        val chars = cameraManager.getCameraCharacteristics(backId)
        val tonemaps = chars.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES) ?: IntArray(0)
        linearTonemapSupported = tonemaps.contains(CameraCharacteristics.TONEMAP_MODE_CONTRAST_CURVE)

        val ht = HandlerThread("sparsh-plantar-cam").apply { start() }
        camThread = ht
        val h = Handler(ht.looper)
        camHandler = h

        val pSurface = Surface(surfaceTexture)
        previewSurface = pSurface
        val ir = ImageReader.newInstance(VisionConstants.PREVIEW_W, VisionConstants.PREVIEW_H, ImageFormat.YUV_420_888, 2)
        analysisReader = ir
        ir.setOnImageAvailableListener({ reader ->
            val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                handleAnalysisFrame(img)
            } finally {
                img.close()
            }
        }, h)

        val opened = CompletableDeferred<Outcome<Unit>>()
        closedDeferred = CompletableDeferred()
        try {
            cameraManager.openCamera(backId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    configureSession(camera, pSurface, ir, opened)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    closeNow()
                    if (!opened.isCompleted) opened.complete(Outcome.Unavailable("CAMERA_OPEN_FAILED"))
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    closeNow()
                    if (!opened.isCompleted) opened.complete(Outcome.Unavailable("CAMERA_OPEN_FAILED", "err=$error"))
                }

                override fun onClosed(camera: CameraDevice) {
                    closedDeferred?.complete(Unit)
                }
            }, h)
        } catch (_: SecurityException) {
            return Outcome.Unavailable("CAMERA_PERMISSION_DENIED")
        } catch (t: Throwable) {
            return Outcome.Unavailable("CAMERA_OPEN_FAILED", t.message.orEmpty())
        }

        return withTimeoutOrNull(3000L) { opened.await() } ?: Outcome.Unavailable("CAMERA_OPEN_FAILED")
    }

    @Suppress("DEPRECATION")
    private fun configureSession(
        camera: CameraDevice,
        pSurface: Surface,
        ir: ImageReader,
        opened: CompletableDeferred<Outcome<Unit>>
    ) {
        val h = camHandler ?: return
        try {
            camera.createCaptureSession(listOf(pSurface, ir.surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    applyPreviewRequest()
                    if (!opened.isCompleted) opened.complete(Outcome.Ok(Unit))
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    if (!opened.isCompleted) opened.complete(Outcome.Unavailable("CAMERA_OPEN_FAILED"))
                }
            }, h)
        } catch (t: Throwable) {
            if (!opened.isCompleted) opened.complete(Outcome.Unavailable("CAMERA_OPEN_FAILED", t.message.orEmpty()))
        }
    }

    fun lockExposureAndWhiteBalance(torchOn: Boolean = torchEnabled) {
        aeAwbLocked = true
        torchEnabled = torchOn
        applyPreviewRequest()
    }

    private fun applyPreviewRequest() {
        val cam = cameraDevice ?: return
        val sess = captureSession ?: return
        val pSurf = previewSurface ?: return
        val ir = analysisReader ?: return
        val h = camHandler ?: return
        try {
            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(pSurf)
                addTarget(ir.surface)
                set(CaptureRequest.CONTROL_AE_LOCK, aeAwbLocked)
                set(CaptureRequest.CONTROL_AWB_LOCK, aeAwbLocked)
                set(CaptureRequest.FLASH_MODE, if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            }.build()
            sess.setRepeatingRequest(req, resultCallback, h)
        } catch (_: Throwable) {
        }
    }

    private val resultCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            lastFlashState = result.get(CaptureResult.FLASH_STATE) ?: CaptureResult.FLASH_STATE_READY
        }
    }

    /** Submits [flash off, torch, torch] burst with <= 60ms gap check; falls back to single frame if needed. */
    suspend fun captureFlashPair(): Outcome<FlashPairCapture> {
        val cam = cameraDevice ?: return Outcome.Unavailable("CAMERA_OPEN_FAILED")
        val sess = captureSession ?: return Outcome.Unavailable("CAMERA_OPEN_FAILED")
        val ir = analysisReader ?: return Outcome.Unavailable("CAMERA_OPEN_FAILED")
        val h = camHandler ?: return Outcome.Unavailable("CAMERA_OPEN_FAILED")

        aeAwbLocked = true
        for (attempt in 1..2) {
            burstOffFrame = null
            burstOnFrame = null
            val def = CompletableDeferred<FlashPairCapture>()
            pendingBurst = def

            try {
                val linearCurve = if (linearTonemapSupported) {
                    val lin = floatArrayOf(0f, 0f, 1f, 1f)
                    TonemapCurve(lin, lin, lin)
                } else null

                fun req(flashOn: Boolean): CaptureRequest = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(ir.surface)
                    set(CaptureRequest.CONTROL_AE_LOCK, true)
                    set(CaptureRequest.CONTROL_AWB_LOCK, true)
                    set(CaptureRequest.FLASH_MODE, if (flashOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                    if (linearCurve != null) {
                        set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_CONTRAST_CURVE)
                        set(CaptureRequest.TONEMAP_CURVE, linearCurve)
                    }
                }.build()

                sess.captureBurst(listOf(req(false), req(true), req(true)), resultCallback, h)
            } catch (t: Throwable) {
                pendingBurst = null
                return Outcome.Unavailable("FLASH_PAIR_FAILED", t.message.orEmpty())
            }

            val pair = withTimeoutOrNull(1200L) { def.await() }
            pendingBurst = null
            if (pair != null && pair.flashAmbientSubtracted) {
                return Outcome.Ok(pair)
            }
            if (attempt == 2 && pair != null) {
                telemetry.update { it.copy(lastEventCode = "FLASH_PAIR_FAILED") }
                return Outcome.Ok(pair)
            }
        }
        telemetry.update { it.copy(lastEventCode = "FLASH_PAIR_FAILED") }
        return Outcome.Unavailable("FLASH_PAIR_FAILED")
    }

    private fun handleAnalysisFrame(img: Image) {
        if (closed.get()) return
        val burst = pendingBurst
        if (burst != null && !burst.isCompleted) {
            val rgb = extractSquareRoiRgb(img, 180)
            if (lastFlashState == CaptureResult.FLASH_STATE_FIRED) {
                if (burstOnFrame == null) burstOnFrame = img.timestamp to rgb
            } else {
                burstOffFrame = img.timestamp to rgb
            }
            val off = burstOffFrame
            val on = burstOnFrame
            if (off != null && on != null) {
                val gapMs = kotlin.math.abs(on.first - off.first) / 1_000_000L
                burst.complete(
                    FlashPairCapture(
                        flashOnRgb = on.second,
                        flashOffRgb = if (gapMs <= VisionConstants.PAIR_MAX_GAP_MS) off.second else null,
                        side = 180,
                        flashAmbientSubtracted = gapMs <= VisionConstants.PAIR_MAX_GAP_MS,
                        isLinearTonemap = linearTonemapSupported
                    )
                )
            }
            return
        }

        // Compute 3x3 Laplacian variance & mean luma on downsampled 160x120 grid + center patch baseline index
        val yPlane = img.planes[0]
        val w = img.width; val h = img.height
        val stepX = max(1, w / 160); val stepY = max(1, h / 120)
        val gw = w / stepX; val gh = h / stepY
        val luma = FloatArray(gw * gh)
        var sumLuma = 0.0
        for (gy in 0 until gh) {
            val py = gy * stepY
            for (gx in 0 until gw) {
                val px = gx * stepX
                val v = (yPlane.buffer.get(py * yPlane.rowStride + px * yPlane.pixelStride).toInt() and 0xFF).toFloat()
                luma[gy * gw + gx] = v
                sumLuma += v
            }
        }
        val meanLuma = (sumLuma / max(luma.size, 1)).toFloat()

        var lapSum = 0.0; var lapSq = 0.0; var lapN = 0
        for (gy in 1 until gh - 1) {
            for (gx in 1 until gw - 1) {
                val c = luma[gy * gw + gx]
                val lap = 4.0 * c - luma[(gy - 1) * gw + gx] - luma[(gy + 1) * gw + gx] - luma[gy * gw + (gx - 1)] - luma[gy * gw + (gx + 1)]
                lapSum += lap; lapSq += lap * lap; lapN++
            }
        }
        val lapMean = if (lapN > 0) lapSum / lapN else 0.0
        val lapVar = if (lapN > 0) (lapSq / lapN - lapMean * lapMean).toFloat().coerceAtLeast(0f) else 0f

        val good = lapVar >= VisionConstants.SHARPNESS_MIN && meanLuma in VisionConstants.LUMA_MIN..VisionConstants.LUMA_MAX
        consecutiveGoodFrames = if (good) (consecutiveGoodFrames + 1).coerceAtMost(10) else 0
        _framing.value = FramingStatus(
            sharpness = lapVar,
            meanLuma = meanLuma,
            sharpAndLit = good,
            readyForCapture = consecutiveGoodFrames >= 5,
            linearTonemapSupported = linearTonemapSupported
        )

        // Update center 96x96 patch log(R/G) baseline estimate
        val uPlane = img.planes[1]; val vPlane = img.planes[2]
        val cx0 = (w - VisionConstants.BASELINE_PATCH_PX) / 2
        val cy0 = (h - VisionConstants.BASELINE_PATCH_PX) / 2
        var rSum = 0.0; var gSum = 0.0; var n = 0
        var py = cy0.coerceAtLeast(0)
        while (py < (cy0 + VisionConstants.BASELINE_PATCH_PX).coerceAtMost(h)) {
            var px = cx0.coerceAtLeast(0)
            while (px < (cx0 + VisionConstants.BASELINE_PATCH_PX).coerceAtMost(w)) {
                val yy = (yPlane.buffer.get(py * yPlane.rowStride + px * yPlane.pixelStride).toInt() and 0xFF).toFloat()
                val ci = (py / 2) * uPlane.rowStride + (px / 2) * uPlane.pixelStride
                val cb = (uPlane.buffer.get(ci).toInt() and 0xFF) - 128f
                val cr = (vPlane.buffer.get(ci).toInt() and 0xFF) - 128f
                rSum += (yy + 1.402f * cr).coerceIn(1f, 255f) / 255.0
                gSum += (yy - 0.344136f * cb - 0.714136f * cr).coerceIn(1f, 255f) / 255.0
                n++
                px += 4
            }
            py += 4
        }
        if (n > 0) {
            latestCenterPatchIndex = ln((rSum / n).coerceAtLeast(1e-4) / (gSum / n).coerceAtLeast(1e-4)).toFloat()
        }
    }

    private fun extractSquareRoiRgb(img: Image, outSide: Int): FloatArray {
        val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
        val roi = minOf(img.width, img.height)
        val x0 = (img.width - roi) / 2
        val y0 = (img.height - roi) / 2
        val out = FloatArray(outSide * outSide * 3)
        for (oy in 0 until outSide) {
            val py = y0 + (oy * roi) / outSide
            for (ox in 0 until outSide) {
                val px = x0 + (ox * roi) / outSide
                val yy = (y.buffer.get(py * y.rowStride + px * y.pixelStride).toInt() and 0xFF).toFloat()
                val ci = (py / 2) * u.rowStride + (px / 2) * u.pixelStride
                val cb = (u.buffer.get(ci).toInt() and 0xFF) - 128f
                val cr = (v.buffer.get(ci).toInt() and 0xFF) - 128f
                val base = (oy * outSide + ox) * 3
                out[base] = ((yy + 1.402f * cr).coerceIn(0f, 255f)) / 255f
                out[base + 1] = ((yy - 0.344136f * cb - 0.714136f * cr).coerceIn(0f, 255f)) / 255f
                out[base + 2] = ((yy + 1.772f * cb).coerceIn(0f, 255f)) / 255f
            }
        }
        return out
    }

    fun closeNow() {
        if (!closed.compareAndSet(false, true)) return
        torchEnabled = false
        try { captureSession?.stopRepeating() } catch (_: Throwable) {}
        try { captureSession?.close() } catch (_: Throwable) {}
        try { cameraDevice?.close() } catch (_: Throwable) {}
        try { analysisReader?.close() } catch (_: Throwable) {}
        try { previewSurface?.release() } catch (_: Throwable) {}
        captureSession = null; cameraDevice = null; analysisReader = null; previewSurface = null
        cameraId?.let { id -> try { cameraManager.setTorchMode(id, false) } catch (_: Throwable) {} }
        camThread?.quitSafely(); camThread = null; camHandler = null
        closedDeferred?.complete(Unit)
    }

    suspend fun closeAndAwait() {
        closeNow()
        withTimeoutOrNull(2000L) { closedDeferred?.await() }
    }

    private fun findBackCamera(): String? {
        for (id in cameraManager.cameraIdList) {
            val c = cameraManager.getCameraCharacteristics(id)
            if (c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) return id
        }
        return cameraManager.cameraIdList.firstOrNull()
    }
}
