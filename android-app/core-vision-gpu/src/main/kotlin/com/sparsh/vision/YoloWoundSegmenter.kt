package com.sparsh.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import com.sparsh.dsp.LesionDetections
import com.sparsh.dsp.PerfusionAnalysis
import com.sparsh.dsp.YoloPostProcessor
import com.sparsh.dsp.model.MlDelegate
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.TelemetrySink
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class LiteRtSession(
    val model: CompiledModel,
    val delegate: MlDelegate,
    val inputs: List<TensorBuffer>,
    val outputs: List<TensorBuffer>,
    val medianLatencyMs: Float
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    val isClosed: Boolean get() = closed.get()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try { inputs.forEach { it.close() } } catch (_: Throwable) {}
        try { outputs.forEach { it.close() } } catch (_: Throwable) {}
        try { model.close() } catch (_: Throwable) {}
    }
}

/**
 * FR-06 / R-06 runtime accelerator cascade: NPU -> GPU -> CPU_XNNPACK.
 * Each attempt is isolated in its own try block so a missing vendor runtime never crashes the app.
 */
class LiteRtSessionFactory(
    private val context: Context,
    private val telemetry: TelemetrySink
) {
    fun open(assetPath: String, allowNpu: Boolean, allowGpu: Boolean): Outcome<LiteRtSession> {
        val attempts = buildList {
            if (allowNpu) add(Accelerator.NPU to MlDelegate.QNN_HTP)
            if (allowGpu) add(Accelerator.GPU to MlDelegate.GPU)
            add(Accelerator.CPU to MlDelegate.CPU_XNNPACK)
        }

        for ((acc, del) in attempts) {
            var compiled: CompiledModel? = null
            var ins: List<TensorBuffer>? = null
            var outs: List<TensorBuffer>? = null
            try {
                compiled = CompiledModel.create(context.assets, assetPath, CompiledModel.Options(acc))
                ins = compiled.createInputBuffers()
                outs = compiled.createOutputBuffers()
                // Warm-up run + 3 timed sanity runs
                compiled.run(ins, outs)
                val times = FloatArray(3)
                for (i in 0 until 3) {
                    val t0 = SystemClock.elapsedRealtimeNanos()
                    compiled.run(ins, outs)
                    times[i] = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6f
                }
                times.sort()
                val medianMs = times[1]
                telemetry.update { it.copy(yoloDelegate = del, yoloInferenceMs = medianMs) }
                return Outcome.Ok(LiteRtSession(compiled, del, ins, outs, medianMs))
            } catch (_: Throwable) {
                try { ins?.forEach { it.close() } } catch (_: Throwable) {}
                try { outs?.forEach { it.close() } } catch (_: Throwable) {}
                try { compiled?.close() } catch (_: Throwable) {}
            }
        }

        telemetry.update { it.copy(yoloDelegate = MlDelegate.NONE, lastEventCode = "VISION_MODEL_FAILED") }
        return Outcome.Unavailable("VISION_MODEL_FAILED")
    }
}

/**
 * FR-06 YOLOv11n-seg on-device lesion segmentation wrapper.
 * Must be created, called, and closed on sparsh-ml-thread.
 */
class YoloWoundSegmenter(
    private val session: LiteRtSession,
    private val telemetry: TelemetrySink,
    private val post: YoloPostProcessor = YoloPostProcessor()
) : AutoCloseable {
    val activeDelegate: MlDelegate get() = session.delegate
    @Volatile var lastInferenceMs: Float = session.medianLatencyMs
        private set

    fun segment(
        rgb640: FloatArray,
        isLeftFoot: Boolean = false,
        coinRingDiameterPx640: Float? = null
    ): LesionDetections? {
        if (session.isClosed) return null
        val t0 = SystemClock.elapsedRealtimeNanos()
        return try {
            session.inputs[0].writeFloat(rgb640)
            session.model.run(session.inputs, session.outputs)
            val out0 = session.outputs[0].readFloat()
            val out1 = session.outputs[1].readFloat()
            val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6f
            lastInferenceMs = ms
            telemetry.update { it.copy(yoloInferenceMs = ms, yoloDelegate = activeDelegate) }
            post.decode(out0, out1, isLeftFoot, coinRingDiameterPx640)
        } catch (_: Throwable) {
            null
        }
    }

    override fun close() {
        session.close()
    }
}

/** Saves 512x512 ROI PNG and 1024x512 side-by-side perfusion+lesion overlay PNG (Section 5.8). */
object CaptureArtifacts {
    fun save(
        filesDir: File,
        sessionId: String,
        roiRgb: FloatArray,
        roiSide: Int,
        perfusion: PerfusionAnalysis,
        detections: LesionDetections?
    ): Pair<String, String> {
        val dir = File(filesDir, "captures/$sessionId").apply { mkdirs() }
        val roiFile = File(dir, "roi.png")
        val overlayFile = File(dir, "overlay.png")

        val outSide = VisionConstants.ROI_ARTIFACT_PX
        val roiPixels = IntArray(outSide * outSide)
        val sidePixels = IntArray(outSide * 2 * outSide)

        for (y in 0 until outSide) {
            val sy = (y * roiSide) / outSide
            val gy = (y * 180) / outSide
            val my = (y * 160) / outSide
            val roiRow = y * outSide
            val sideRow = y * outSide * 2
            for (x in 0 until outSide) {
                val sx = (x * roiSide) / outSide
                val gx = (x * 180) / outSide
                val mx = (x * 160) / outSide
                val base = (sy * roiSide + sx) * 3
                val r = (roiRgb[base].coerceIn(0f, 1f) * 255f).toInt()
                val g = (roiRgb[base + 1].coerceIn(0f, 1f) * 255f).toInt()
                val b = (roiRgb[base + 2].coerceIn(0f, 1f) * 255f).toInt()
                val px = Color.rgb(r, g, b)
                roiPixels[roiRow + x] = px
                sidePixels[sideRow + x] = px

                // Overlay pixel on right half
                val d = perfusion.gridDelta180[gy * 180 + gx]
                var or = r; var og = g; var ob = b
                val absD = abs(d)
                if (absD > 0.10f) {
                    val alpha = (0.45f * ((absD - 0.10f) / 0.35f).coerceIn(0f, 1f))
                    val hr = if (d >= 0f) 242 else 51
                    val hg = if (d >= 0f) 64 else 140
                    val hb = if (d >= 0f) 51 else 242
                    or = (r * (1f - alpha) + hr * alpha).toInt()
                    og = (g * (1f - alpha) + hg * alpha).toInt()
                    ob = (b * (1f - alpha) + hb * alpha).toInt()
                }
                if (detections != null && detections.unionMask160[my * 160 + mx]) {
                    or = (or * 0.5f + 34 * 0.5f).toInt()
                    og = (og * 0.5f + 211 * 0.5f).toInt()
                    ob = (ob * 0.5f + 238 * 0.5f).toInt()
                }
                sidePixels[sideRow + outSide + x] = Color.rgb(or, og, ob)
            }
        }

        val roiBmp = Bitmap.createBitmap(roiPixels, outSide, outSide, Bitmap.Config.ARGB_8888)
        val sideBySide = Bitmap.createBitmap(sidePixels, outSide * 2, outSide, Bitmap.Config.ARGB_8888)

        FileOutputStream(roiFile).use { roiBmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        FileOutputStream(overlayFile).use { sideBySide.compress(Bitmap.CompressFormat.PNG, 95, it) }
        roiBmp.recycle()
        sideBySide.recycle()
        return roiFile.absolutePath to overlayFile.absolutePath
    }
}
