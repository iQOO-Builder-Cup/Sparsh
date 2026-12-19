package com.sparsh.app.ui.exam

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.lifecycle.PhaseAResource
import com.sparsh.app.ui.common.PermissionDeniedCard
import com.sparsh.app.ui.common.SparshTopBar
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.PerfusionPairAnalyzer
import com.sparsh.dsp.model.MlDelegate
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PlantarVisionResult
import com.sparsh.vision.CaptureArtifacts
import com.sparsh.vision.LiteRtSessionFactory
import com.sparsh.vision.PerfusionRenderer
import com.sparsh.vision.PlantarCameraController
import com.sparsh.vision.VisionConstants
import com.sparsh.vision.YoloWoundSegmenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * SCR-07 Plantar Vision & Adreno GLES 3.2 Relative Perfusion Screen (FR-06, Section 5.5–5.8 & 7.3).
 *
 * - Full-bleed GLSurfaceView + PerfusionRenderer (0 CPU copy on live preview).
 * - Foot Scan / Palm Blanching Demo toggle, opacity slider (0..0.65), Lock Baseline, optional 27 mm ₹10 coin ring.
 * - Mandatory honest label always visible:
 *   "Relative Optical Perfusion Index (Δ vs. own baseline — NOT temperature °C, NOT SpO2/StO2)"
 * - On Capture & Analyze: Flash-On/Off pair -> PerfusionPairAnalyzer -> YOLOv11n-seg -> save PNGs ->
 *   Phase A hard memory barrier ("Releasing Camera & Loading Offline AI…").
 */
@Composable
fun PlantarVisionScreen(
    container: AppContainer,
    initialMode: String = "FOOT",
    activeProfileName: String? = null,
    onComplete: (PlantarVisionResult?) -> Unit,
    onOpenHud: () -> Unit,
    onBack: () -> Unit = { onComplete(null) }
) {
    val c = LocalSparshColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang by container.settings.preferredLangFlow.collectAsState()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    var mode by remember { mutableStateOf(initialMode) } // "FOOT" | "PALM_DEMO"
    var overlayAlpha by remember { mutableFloatStateOf(0.45f) }
    var coinRingEnabled by remember { mutableStateOf(false) }
    var coinRingDiameterFrac by remember { mutableFloatStateOf(0.22f) } // fraction of 640px ROI width
    var capturing by remember { mutableStateOf(false) }
    var barrierActive by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf(ctx.getString(R.string.plantar_align)) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var capturedResult by remember { mutableStateOf<PlantarVisionResult?>(null) }
    var showOverlayInReview by remember { mutableStateOf(true) }

    BackHandler(enabled = capturedResult != null && !capturing) {
        capturedResult = null
    }

    val renderer = remember { PerfusionRenderer(ctx, container.telemetry) }
    val camController = remember { PlantarCameraController(ctx, container.telemetry) }
    val framing by camController.framing.collectAsState()
    val fps by renderer.fps.collectAsState()
    val shaderFailed by renderer.shaderFailed.collectAsState()

    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var segmenter by remember { mutableStateOf<YoloWoundSegmenter?>(null) }

    // Open YOLOv11n-seg on sparsh-ml-thread (gracefully null if asset not yet trained/copied)
    LaunchedEffect(hasCameraPerm) {
        if (!hasCameraPerm) return@LaunchedEffect
        val def = CompletableDeferred<YoloWoundSegmenter?>()
        container.mlExecutor.execute {
            val factory = LiteRtSessionFactory(ctx, container.telemetry)
            val res = factory.open(
                assetPath = "models/yolo11n_dfu_int8.tflite",
                allowNpu = !container.settings.forceCpuVision,
                allowGpu = !container.settings.forceCpuVision
            )
            def.complete(if (res is Outcome.Ok) YoloWoundSegmenter(res.value, container.telemetry) else null)
        }
        segmenter = def.await()
    }

    // Register Phase A resources for deterministic barrier release
    DisposableEffect(renderer, camController) {
        val camRes = object : PhaseAResource {
            override val name = "plantar-camera"
            override suspend fun closeAndAwait() = camController.closeAndAwait()
        }
        val glRes = object : PhaseAResource {
            override val name = "plantar-gl-renderer"
            override suspend fun closeAndAwait() {
                glViewRef?.queueEvent { renderer.releaseOnGlThread() }
                glViewRef?.onPause()
            }
        }
        val yoloRes = object : PhaseAResource {
            override val name = "plantar-yolo-model"
            override suspend fun closeAndAwait() {
                val seg = segmenter ?: return
                segmenter = null
                val done = CompletableDeferred<Unit>()
                container.mlExecutor.execute {
                    try { seg.close() } catch (_: Throwable) {} finally { done.complete(Unit) }
                }
                done.await()
            }
        }
        container.lifecycle.register(camRes)
        container.lifecycle.register(glRes)
        container.lifecycle.register(yoloRes)

        onDispose {
            scope.launch {
                camController.closeAndAwait()
                glViewRef?.queueEvent { renderer.releaseOnGlThread() }
                glViewRef?.onPause()
                segmenter?.let { seg ->
                    segmenter = null
                    container.mlExecutor.execute { try { seg.close() } catch (_: Throwable) {} }
                }
                container.lifecycle.unregister(camRes)
                container.lifecycle.unregister(glRes)
                container.lifecycle.unregister(yoloRes)
            }
        }
    }

    LaunchedEffect(hasCameraPerm) {
        if (!hasCameraPerm) return@LaunchedEffect
        val st = renderer.surfaceTextureReady().await()
        val opened = camController.open(st)
        if (opened is Outcome.Unavailable) {
            statusText = ctx.getString(R.string.plantar_cam_unavail_fmt, opened.code)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        SparshTopBar(
            title = stringResource(R.string.plantar_title),
            profileLabel = activeProfileName,
            lang = lang,
            onToggleLang = { container.settings.preferredLang = if (lang == "hi") "en" else "hi" },
            onOpenHud = onOpenHud,
            onBack = {
                if (!capturing) {
                    if (capturedResult != null) {
                        capturedResult = null
                    } else {
                        scope.launch {
                            barrierActive = true
                            container.lifecycle.closeCameraAndVision()
                            onBack()
                        }
                    }
                }
            }
        )

        if (barrierActive) {
            Box(modifier = Modifier.testTag("box_barrier").fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(color = c.accent)
                    Text(
                        stringResource(R.string.barrier_text),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.textPrimary
                    )
                    Text(stringResource(R.string.barrier_sub), fontSize = 13.sp, color = c.textSecondary)
                }
            }
            return
        }

        if (!hasCameraPerm) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                PermissionDeniedCard(
                    title = stringResource(R.string.plantar_perm_title),
                    body = stringResource(R.string.plantar_perm_body),
                    onSkip = {
                        scope.launch {
                            barrierActive = true
                            container.lifecycle.closeCameraAndVision()
                            onComplete(null)
                        }
                    },
                    onRetryPermission = { permLauncher.launch(Manifest.permission.CAMERA) }
                )
            }
            return
        }

        // Wrap preview + controls in a Box so Capture Review overlays without destroying the GL/Camera2 surface.
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
        Column(modifier = Modifier.fillMaxSize()) {
        // Camera + GLES 3.2 preview box
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    GLSurfaceView(context).apply {
                        setEGLContextClientVersion(3)
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        glViewRef = this
                    }
                }
            )

            // Foot silhouette / Palm crosshair + optional ₹10 coin ring overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val side = size.minDimension * 0.78f
                val left = (size.width - side) / 2f
                val top = (size.height - side) / 2f
                drawRect(
                    color = if (framing.readyForCapture) c.emerald else c.accent,
                    topLeft = Offset(left, top),
                    size = Size(side, side),
                    style = Stroke(width = 3.dp.toPx())
                )
                if (mode == "FOOT") {
                    // Foot silhouette oval inside ROI
                    drawOval(
                        color = Color.White.copy(alpha = 0.45f),
                        topLeft = Offset(left + side * 0.26f, top + side * 0.08f),
                        size = Size(side * 0.48f, side * 0.84f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                } else {
                    // Palm center 96x96 baseline target
                    val patch = side * 0.20f
                    drawRect(
                        color = c.amber,
                        topLeft = Offset(size.width / 2f - patch / 2f, size.height / 2f - patch / 2f),
                        size = Size(patch, patch),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                if (coinRingEnabled) {
                    val r = (side * coinRingDiameterFrac) / 2f
                    drawCircle(
                        color = c.amber,
                        radius = r,
                        center = Offset(left + side * 0.80f, top + side * 0.78f),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }

            // Top overlay badges: FPS + Framing gate + Shader status
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val frameLabel = if (framing.readyForCapture) {
                        stringResource(R.string.frame_sharp)
                    } else {
                        stringResource(R.string.frame_blur)
                    }
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            frameLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (framing.readyForCapture) c.emerald else c.amber
                        )
                    }
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("${"%.0f".format(Locale.US, fps)} FPS · GLES 3.2", fontSize = 12.sp, color = Color(0xFF67E8F9))
                    }
                }
                if (shaderFailed) {
                    Text(
                        stringResource(R.string.shader_fallback_note),
                        fontSize = 12.sp,
                        color = c.amber,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Mandatory honest label pinned at bottom of preview (HAZ-24, SAF-01)
            Box(
                modifier = Modifier
                    .testTag("lbl_perfusion_disclaimer")
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    stringResource(R.string.perfusion_label),
                    fontSize = 11.sp,
                    color = Color.White
                )
            }
        }

        // Bottom controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .navigationBarsPadding()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (captureError != null) {
                Text(
                    text = captureError.orEmpty(),
                    fontSize = 12.sp,
                    color = c.coral,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.coralSoft, RoundedCornerShape(10.dp))
                        .border(1.dp, c.coral.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            val footLbl = stringResource(R.string.mode_foot_scan)
            val palmLbl = stringResource(R.string.mode_palm_demo)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { mode = "FOOT" },
                    modifier = Modifier.testTag("btn_mode_foot").weight(1f)
                ) {
                    Text(if (mode == "FOOT") "✓ $footLbl" else footLbl, fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = { mode = "PALM_DEMO" },
                    modifier = Modifier.testTag("btn_mode_palm").weight(1f)
                ) {
                    Text(if (mode == "PALM_DEMO") "✓ $palmLbl" else palmLbl, fontSize = 12.sp)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.overlay_label), fontSize = 12.sp, color = c.textSecondary)
                Slider(
                    value = overlayAlpha,
                    onValueChange = {
                        overlayAlpha = it
                        renderer.setOverlayAlpha(it)
                    },
                    valueRange = 0f..VisionConstants.OVERLAY_ALPHA_MAX,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        camController.lockExposureAndWhiteBalance(true)
                        renderer.setBaseline(camController.latestBaselineIndex())
                        statusText = ctx.getString(R.string.baseline_locked)
                    },
                    modifier = Modifier.testTag("btn_lock_baseline")
                ) {
                    Text(stringResource(R.string.btn_lock_baseline), fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val coinLbl = stringResource(R.string.coin_ring_label)
                OutlinedButton(
                    onClick = { coinRingEnabled = !coinRingEnabled },
                    modifier = Modifier.testTag("btn_coin_ring")
                ) {
                    Text(if (coinRingEnabled) "✓ $coinLbl" else coinLbl, fontSize = 12.sp)
                }
                if (coinRingEnabled) {
                    Slider(
                        value = coinRingDiameterFrac,
                        onValueChange = { coinRingDiameterFrac = it },
                        valueRange = 0.10f..0.40f,
                        modifier = Modifier.weight(1f).padding(start = 8.dp)
                    )
                } else {
                    Text(statusText, fontSize = 12.sp, color = c.textSecondary)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        if (capturing) return@OutlinedButton
                        scope.launch {
                            barrierActive = true
                            container.lifecycle.closeCameraAndVision()
                            onComplete(null)
                        }
                    },
                    modifier = Modifier.testTag("btn_plantar_skip").weight(1f).height(56.dp)
                ) {
                    Text(stringResource(R.string.btn_skip))
                }
                Button(
                    onClick = {
                        if (capturing) return@Button
                        captureError = null
                        capturing = true
                        scope.launch {
                            try {
                                val pairRes = camController.captureFlashPair()
                                when (pairRes) {
                                    is Outcome.Ok -> {
                                        val pair = pairRes.value
                                        val perfusion = withContext(Dispatchers.Default) {
                                            PerfusionPairAnalyzer.analyze(
                                                flashOnLinear = pair.flashOnRgb,
                                                flashOffLinear = pair.flashOffRgb,
                                                side = pair.side,
                                                isLeftFoot = false,
                                                isLinearInput = pair.isLinearTonemap
                                            )
                                        }
                                        val seg = segmenter
                                        val detections = if (seg != null && mode == "FOOT") {
                                            val rgb640 = withContext(Dispatchers.Default) {
                                                upsample180To640(pair.flashOnRgb)
                                            }
                                            val coinPx = if (coinRingEnabled) coinRingDiameterFrac * 640f else null
                                            val segDef = CompletableDeferred<com.sparsh.dsp.LesionDetections?>()
                                            container.mlExecutor.execute {
                                                segDef.complete(seg.segment(rgb640, isLeftFoot = false, coinRingDiameterPx640 = coinPx))
                                            }
                                            segDef.await()
                                        } else null

                                        val (roiPath, overlayPath) = withContext(Dispatchers.IO) {
                                            CaptureArtifacts.save(
                                                filesDir = ctx.filesDir,
                                                sessionId = container.session.value.activeReportId ?: "plantar_${System.currentTimeMillis()}",
                                                roiRgb = pair.flashOnRgb,
                                                roiSide = pair.side,
                                                perfusion = perfusion,
                                                detections = detections
                                            )
                                        }
                                        val result = PlantarVisionResult(
                                            mode = mode,
                                            flashAmbientSubtracted = pair.flashAmbientSubtracted,
                                            baselinePerfusionIndex = perfusion.baselinePerfusionIndex,
                                            maxRelativePerfusionDelta = perfusion.maxRelativePerfusionDelta,
                                            peakZoneName = perfusion.peakZoneName,
                                            lesionCount = detections?.lesionCount ?: 0,
                                            maxLesionConfidence = detections?.maxLesionConfidence ?: 0f,
                                            lesionAreaPct = detections?.lesionAreaPct ?: 0f,
                                            coinCalibratedAreaCm2 = if (coinRingEnabled) detections?.coinCalibratedAreaCm2 else null,
                                            activeDelegate = seg?.activeDelegate ?: MlDelegate.NONE,
                                            inferenceMs = seg?.lastInferenceMs ?: 0f,
                                            roiImageUri = roiPath,
                                            overlayImageUri = overlayPath
                                        )
                                        showOverlayInReview = true
                                        capturedResult = result
                                        statusText = if (pair.flashAmbientSubtracted) {
                                            "Captured (Flash-On − Flash-Off pair)"
                                        } else {
                                            "Captured (single-frame fallback)"
                                        }
                                    }
                                    is Outcome.Unavailable -> {
                                        captureError = "Capture failed (${pairRes.code}${if (pairRes.detail.isNotBlank()) ": ${pairRes.detail}" else ""}). Hold steady and retry."
                                    }
                                    is Outcome.Retry -> {
                                        captureError = "Capture busy (${pairRes.code}). Hold steady and try again."
                                    }
                                }
                            } catch (t: Throwable) {
                                captureError = "Capture error: ${t.message ?: t::class.java.simpleName}"
                            } finally {
                                capturing = false
                            }
                        }
                    },
                    enabled = !capturing,
                    modifier = Modifier.testTag("btn_plantar_capture").weight(1.4f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.emerald, contentColor = Color.White)
                ) {
                    Text(
                        if (capturing) stringResource(R.string.btn_analyzing) else stringResource(R.string.btn_capture_analyze),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        }

        val review = capturedResult
        if (review != null) {
            PlantarCaptureReviewOverlay(
                result = review,
                showOverlay = showOverlayInReview,
                onToggleOverlay = { showOverlayInReview = it },
                onRetake = { capturedResult = null },
                onSaveAndFinish = {
                    scope.launch {
                        barrierActive = true
                        container.lifecycle.closeCameraAndVision()
                        onComplete(review)
                    }
                }
            )
        }
        }
    }
}

@Composable
private fun PlantarCaptureReviewOverlay(
    result: PlantarVisionResult,
    showOverlay: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    onRetake: () -> Unit,
    onSaveAndFinish: () -> Unit
) {
    val c = LocalSparshColors.current
    val displayPath = if (showOverlay) result.overlayImageUri else result.roiImageUri
    val bmp = remember(displayPath) { BitmapFactory.decodeFile(displayPath) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onToggleOverlay(true) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (showOverlay) "✓ Side-by-Side Map" else "Side-by-Side Map", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { onToggleOverlay(false) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (!showOverlay) "✓ Raw Sole ROI" else "Raw Sole ROI", fontSize = 12.sp)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (showOverlay) Modifier.aspectRatio(2f) else Modifier.aspectRatio(1f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(1.dp, c.border, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Captured sole perfusion preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("Saved image could not be decoded", color = Color.White, fontSize = 13.sp)
                }
            }

            Text(
                text = if (showOverlay) {
                    "Left: Raw Sole ROI · Right: Relative Perfusion Δ Map (red = higher Δ, blue = lower Δ vs. baseline)"
                } else {
                    "Cropped upright 512×512 sole ROI stored locally on device"
                },
                fontSize = 12.sp,
                color = c.textSecondary
            )

            Text(
                text = stringResource(R.string.perfusion_label),
                fontSize = 11.sp,
                color = c.amber,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.amberSoft, RoundedCornerShape(10.dp))
                    .border(1.dp, c.amber.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surface, RoundedCornerShape(16.dp))
                    .border(1.dp, c.border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewMetricRow("Mode", if (result.mode == "PALM_DEMO") "Palm Blanching Demo" else "Foot Scan")
                ReviewMetricRow(
                    "Ambient Subtraction",
                    if (result.flashAmbientSubtracted) "Flash-On − Flash-Off pair" else "Single-frame fallback"
                )
                ReviewMetricRow("Baseline Index", "%.3f".format(Locale.US, result.baselinePerfusionIndex))
                ReviewMetricRow("Max Relative Δ", "%.3f".format(Locale.US, result.maxRelativePerfusionDelta))
                ReviewMetricRow("Peak Zone", result.peakZoneName)
                ReviewMetricRow(
                    "Suspected Lesions",
                    if (result.activeDelegate == MlDelegate.NONE) {
                        "Not run (YOLO model not bundled)"
                    } else {
                        "${result.lesionCount} (${"%.2f".format(Locale.US, result.lesionAreaPct)}%)"
                    }
                )
                result.coinCalibratedAreaCm2?.let { area ->
                    ReviewMetricRow("Coin-Calibrated Area", "%.2f cm²".format(Locale.US, area))
                }
                ReviewMetricRow(
                    "Delegate / Latency",
                    if (result.activeDelegate == MlDelegate.NONE) "Optical DSP only" else "${result.activeDelegate.name} · ${"%.1f".format(Locale.US, result.inferenceMs)} ms"
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRetake,
                modifier = Modifier.weight(1f).height(54.dp)
            ) {
                Text("Retake Scan")
            }
            Button(
                onClick = onSaveAndFinish,
                modifier = Modifier.weight(1.4f).height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emerald, contentColor = Color.White)
            ) {
                Text("Save & Return Home", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ReviewMetricRow(label: String, value: String) {
    val c = LocalSparshColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.5.sp, color = c.textSecondary)
        Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
    }
}

private fun upsample180To640(rgb180: FloatArray): FloatArray {
    val out = FloatArray(640 * 640 * 3)
    for (y in 0 until 640) {
        val sy = (y * 180) / 640
        for (x in 0 until 640) {
            val sx = (x * 180) / 640
            val src = (sy * 180 + sx) * 3
            val dst = (y * 640 + x) * 3
            out[dst] = rgb180[src]
            out[dst + 1] = rgb180[src + 1]
            out[dst + 2] = rgb180[src + 2]
        }
    }
    return out
}
