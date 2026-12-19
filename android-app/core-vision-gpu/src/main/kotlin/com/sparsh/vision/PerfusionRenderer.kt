package com.sparsh.vision

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES32
import android.opengl.GLSurfaceView
import android.os.SystemClock
import com.sparsh.dsp.model.TelemetrySink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

object VisionConstants {
    const val PREVIEW_W = 960
    const val PREVIEW_H = 720
    const val ROI_SIDE_PX = 720
    const val MODEL_INPUT_PX = 640
    const val ROI_ARTIFACT_PX = 512
    const val SHARPNESS_MIN = 60f
    const val LUMA_MIN = 60f
    const val LUMA_MAX = 200f
    const val PAIR_MAX_GAP_MS = 60L
    const val GLARE_LEVEL = 0.95f
    const val OVERLAY_ALPHA_MAX = 0.65f
    const val BASELINE_PATCH_PX = 96
}

/**
 * FR-06 OpenGL ES 3.2 Adreno GPU Relative Perfusion shader renderer (Section 5.6).
 * Samples Camera2 SurfaceTexture directly via samplerExternalOES — zero CPU pixel copy on live preview.
 */
class PerfusionRenderer(
    private val context: Context,
    private val telemetry: TelemetrySink
) : GLSurfaceView.Renderer {

    private val surfaceReady = CompletableDeferred<SurfaceTexture>()
    private val released = AtomicBoolean(false)

    private var surfaceTexture: SurfaceTexture? = null
    private var oesTexId: Int = 0
    private var programId: Int = 0
    private var fallbackProgramId: Int = 0
    private var useFallback = false

    private var uTexMatrixLoc = -1
    private var uBaselineLoc = -1
    private var uAlphaLoc = -1
    private var uSensLoc = -1
    private var fbTexMatrixLoc = -1

    @Volatile private var baselineIndex: Float = 0.44f
    @Volatile private var overlayAlpha: Float = 0.45f
    @Volatile private var sensitivity: Float = 3.5f

    private val texMatrix = FloatArray(16)
    private val frameTimesNs = LongArray(30)
    private var frameCount = 0

    private val _fps = MutableStateFlow(0f)
    val fps: StateFlow<Float> = _fps

    private val _shaderMs = MutableStateFlow(0f)
    val shaderMs: StateFlow<Float> = _shaderMs

    private val _shaderFailed = MutableStateFlow(false)
    val shaderFailed: StateFlow<Boolean> = _shaderFailed

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            // x, y, u, v (triangle strip)
            put(floatArrayOf(
                -1f, -1f, 0f, 0f,
                 1f, -1f, 1f, 0f,
                -1f,  1f, 0f, 1f,
                 1f,  1f, 1f, 1f
            ))
            position(0)
        }

    fun surfaceTextureReady(): Deferred<SurfaceTexture> = surfaceReady
    fun setBaseline(index: Float) { baselineIndex = index }
    fun setOverlayAlpha(alpha: Float) { overlayAlpha = alpha.coerceIn(0f, VisionConstants.OVERLAY_ALPHA_MAX) }
    fun setSensitivity(s: Float) { sensitivity = s.coerceIn(0.5f, 8f) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val tex = IntArray(1)
        GLES32.glGenTextures(1, tex, 0)
        oesTexId = tex[0]
        GLES32.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES32.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES32.GL_TEXTURE_MIN_FILTER, GLES32.GL_LINEAR)
        GLES32.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES32.GL_TEXTURE_MAG_FILTER, GLES32.GL_LINEAR)
        GLES32.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES32.GL_TEXTURE_WRAP_S, GLES32.GL_CLAMP_TO_EDGE)
        GLES32.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES32.GL_TEXTURE_WRAP_T, GLES32.GL_CLAMP_TO_EDGE)

        val fragSrc = context.resources.openRawResource(R.raw.perfusion_frag).bufferedReader().use { it.readText() }
        programId = linkProgram(VERTEX_SRC, fragSrc)
        if (programId == 0) {
            useFallback = true
            _shaderFailed.value = true
            telemetry.update { it.copy(lastEventCode = "GL_SHADER_FAILED") }
            fallbackProgramId = linkProgram(VERTEX_SRC, FALLBACK_FRAG_SRC)
            if (fallbackProgramId != 0) {
                fbTexMatrixLoc = GLES32.glGetUniformLocation(fallbackProgramId, "uTexMatrix")
            }
        } else {
            uTexMatrixLoc = GLES32.glGetUniformLocation(programId, "uTexMatrix")
            uBaselineLoc = GLES32.glGetUniformLocation(programId, "uBaselineIndex")
            uAlphaLoc = GLES32.glGetUniformLocation(programId, "uOverlayAlpha")
            uSensLoc = GLES32.glGetUniformLocation(programId, "uSensitivity")
        }

        val st = SurfaceTexture(oesTexId).apply {
            setDefaultBufferSize(VisionConstants.PREVIEW_W, VisionConstants.PREVIEW_H)
        }
        surfaceTexture = st
        released.set(false)
        if (!surfaceReady.isCompleted) surfaceReady.complete(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES32.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (released.get()) return
        val st = surfaceTexture ?: return
        try {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (_: Throwable) {
            return
        }

        val sampleTiming = (frameCount % 30) == 0
        val tDrawStart = if (sampleTiming) SystemClock.elapsedRealtimeNanos() else 0L

        GLES32.glClearColor(0.043f, 0.067f, 0.090f, 1f)
        GLES32.glClear(GLES32.GL_COLOR_BUFFER_BIT)

        val activeProg = if (useFallback) fallbackProgramId else programId
        if (activeProg != 0) {
            GLES32.glUseProgram(activeProg)
            GLES32.glActiveTexture(GLES32.GL_TEXTURE0)
            GLES32.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)

            if (useFallback) {
                GLES32.glUniformMatrix4fv(fbTexMatrixLoc, 1, false, texMatrix, 0)
            } else {
                GLES32.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
                GLES32.glUniform1f(uBaselineLoc, baselineIndex)
                GLES32.glUniform1f(uAlphaLoc, overlayAlpha)
                GLES32.glUniform1f(uSensLoc, sensitivity)
            }

            quadVertices.position(0)
            GLES32.glEnableVertexAttribArray(0)
            GLES32.glVertexAttribPointer(0, 2, GLES32.GL_FLOAT, false, 16, quadVertices)
            quadVertices.position(2)
            GLES32.glEnableVertexAttribArray(1)
            GLES32.glVertexAttribPointer(1, 2, GLES32.GL_FLOAT, false, 16, quadVertices)
            GLES32.glDrawArrays(GLES32.GL_TRIANGLE_STRIP, 0, 4)
            GLES32.glDisableVertexAttribArray(0)
            GLES32.glDisableVertexAttribArray(1)
        }

        if (sampleTiming) {
            GLES32.glFinish()
            val ms = (SystemClock.elapsedRealtimeNanos() - tDrawStart) / 1e6f
            _shaderMs.value = ms
            telemetry.update { it.copy(shaderMs = ms) }
        }

        val now = SystemClock.elapsedRealtimeNanos()
        val idx = frameCount % 30
        val prev = frameTimesNs[idx]
        frameTimesNs[idx] = now
        frameCount++
        if (frameCount > 30 && prev > 0L) {
            val dtSec = (now - prev) * 1e-9f
            if (dtSec > 0f) {
                val curFps = 30f / dtSec
                _fps.value = curFps
                if (frameCount % 15 == 0) {
                    telemetry.update { it.copy(visionFps = curFps) }
                }
            }
        }
    }

    fun releaseOnGlThread() {
        if (!released.compareAndSet(false, true)) return
        try {
            if (programId != 0) GLES32.glDeleteProgram(programId)
            if (fallbackProgramId != 0) GLES32.glDeleteProgram(fallbackProgramId)
            if (oesTexId != 0) GLES32.glDeleteTextures(1, intArrayOf(oesTexId), 0)
        } catch (_: Throwable) {
        }
        programId = 0
        fallbackProgramId = 0
        oesTexId = 0
        try { surfaceTexture?.release() } catch (_: Throwable) {}
        surfaceTexture = null
    }

    private fun linkProgram(vSrc: String, fSrc: String): Int {
        val vs = compileShader(GLES32.GL_VERTEX_SHADER, vSrc)
        val fs = compileShader(GLES32.GL_FRAGMENT_SHADER, fSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES32.glCreateProgram()
        GLES32.glAttachShader(prog, vs)
        GLES32.glAttachShader(prog, fs)
        GLES32.glLinkProgram(prog)
        val status = IntArray(1)
        GLES32.glGetProgramiv(prog, GLES32.GL_LINK_STATUS, status, 0)
        GLES32.glDeleteShader(vs)
        GLES32.glDeleteShader(fs)
        if (status[0] == 0) {
            GLES32.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES32.glCreateShader(type)
        GLES32.glShaderSource(s, src)
        GLES32.glCompileShader(s)
        val status = IntArray(1)
        GLES32.glGetShaderiv(s, GLES32.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES32.glDeleteShader(s)
            return 0
        }
        return s
    }

    companion object {
        private const val VERTEX_SRC = """#version 300 es
layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aTexCoord;
uniform mat4 uTexMatrix;
out vec2 vTexCoord;
void main() {
    gl_Position = vec4(aPosition, 0.0, 1.0);
    vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
}
"""
        private const val FALLBACK_FRAG_SRC = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;
uniform samplerExternalOES uCamTex;
in vec2 vTexCoord;
out vec4 fragColor;
void main() {
    fragColor = vec4(texture(uCamTex, vTexCoord).rgb, 1.0);
}
"""
    }
}
