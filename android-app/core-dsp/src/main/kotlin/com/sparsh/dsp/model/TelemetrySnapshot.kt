package com.sparsh.dsp.model

/** Pure-Kotlin live telemetry snapshot consumed by Judge Silicon Telemetry HUD and HackMatrix overlay. */
data class TelemetrySnapshot(
    val airplaneModeOn: Boolean = false,
    val sessionTxBytes: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val lifecyclePhase: String = "IDLE",
    val halKind: String = "REAL_ANDROID",
    val pssMb: Float = 0f,
    val totalRamGb: Float = 0f,
    val thermalHeadroom: Float = 0f,
    val lraDriverMode: LraDriverMode = LraDriverMode.UNSUPPORTED,
    val deadzoneAmpMin: Int = 0,
    val lraPeakOrAliasHz: Float = 0f,
    val actuatorLatencyMs: Float = 0f,
    val imuActualHz: Float = 0f,
    val imuJitterMs: Float = 0f,
    val imuWarning: String? = null,
    val acousticMasking: AcousticMaskingState = AcousticMaskingState.UNMASKED_QUIET_ROOM,
    val vlmModelName: String = "Gemma 3n E2B INT4",
    val vlmBackend: String = "NONE",
    val vlmTtftMs: Long = 0L,
    val vlmTokensPerSec: Float = 0f,
    val uiFps: Float = 0f,
    val uiFrameP95Ms: Float = 0f,
    val uiJankPct: Float = 0f,
    val displayMaxHz: Float = 60f,
    val coldStartMs: Long = 0L,
    val lastRouteMs: Long = 0L,
    val visionFps: Float = 0f,
    val shaderMs: Float = 0f,
    val yoloDelegate: MlDelegate = MlDelegate.NONE,
    val yoloInferenceMs: Float = 0f,
    val lastEventCode: String? = null
) {
    fun toCompactJson(): String =
        """{"airplane":$airplaneModeOn,"tx":$sessionTxBytes,"rx":$sessionRxBytes,"phase":"$lifecyclePhase","hal":"$halKind","pssMb":${"%.1f".format(java.util.Locale.US, pssMb)},"thermal":${"%.2f".format(java.util.Locale.US, thermalHeadroom)},"lra":"${lraDriverMode.name}","imuHz":${"%.1f".format(java.util.Locale.US, imuActualHz)},"masking":"${acousticMasking.name}","vlmBackend":"$vlmBackend","tokSec":${"%.1f".format(java.util.Locale.US, vlmTokensPerSec)},"uiFps":${"%.1f".format(java.util.Locale.US, uiFps)},"frameP95Ms":${"%.2f".format(java.util.Locale.US, uiFrameP95Ms)},"jankPct":${"%.1f".format(java.util.Locale.US, uiJankPct)},"coldStartMs":$coldStartMs}"""
}

fun interface TelemetrySink {
    fun update(transform: (TelemetrySnapshot) -> TelemetrySnapshot)
}
