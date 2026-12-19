package com.sparsh.app

import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.sparsh.app.ui.Routes
import com.sparsh.app.ui.SparshNavHost
import com.sparsh.app.ui.theme.SparshTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : ComponentActivity() {

    companion object {
        private val nextInstanceId = AtomicInteger(0)
        @Volatile
        private var currentOwnerInstanceId: Int = 0
    }

    private val instanceId: Int = nextInstanceId.incrementAndGet()

    private val _volumeResponses = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    val volumeResponses = _volumeResponses.asSharedFlow()

    private val _externalRoute = MutableStateFlow<String?>(null)

    @Volatile
    var captureVolumeKeysForExam: Boolean = false

    private val soakStarted = AtomicBoolean(false)
    private val firstFrameRecorded = AtomicBoolean(false)

    private var frameMetricsThread: HandlerThread? = null
    private var frameMetricsListener: Window.OnFrameMetricsAvailableListener? = null
    private var lastVsyncNs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentOwnerInstanceId = instanceId
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        val sparshApp = application as SparshApp
        val container = sparshApp.container

        val initialRoute = resolveRequestedRoute(intent)
        if (initialRoute == Routes.HW_BENCH && !container.settings.liveOverlayEnabled) {
            container.settings.liveOverlayEnabled = true
        }

        attachFrameMetricsMonitor(container)

        lifecycleScope.launch {
            while (isActive) {
                container.telemetry.refreshSystemMetrics()
                delay(500L)
            }
        }

        handleSoakIntentIfPresent(intent, container)

        setContent {
            val externalRoute by _externalRoute.collectAsState()

            LaunchedEffect(Unit) {
                if (firstFrameRecorded.compareAndSet(false, true)) {
                    val coldMs = (SystemClock.elapsedRealtime() - sparshApp.appCreateElapsedMs).coerceAtLeast(1L)
                    container.telemetry.recordColdStartMs(coldMs)
                    runCatching { reportFullyDrawn() }
                }
            }

            SparshTheme(daylight = true) {
                SparshNavHost(
                    container = container,
                    volumeResponses = volumeResponses,
                    onBindVolumeCapture = { active -> captureVolumeKeysForExam = active },
                    initialRoute = initialRoute,
                    externalRoute = externalRoute,
                    onExternalRouteConsumed = { _externalRoute.value = null }
                )
            }
        }
    }

    private fun attachFrameMetricsMonitor(container: AppContainer) {
        val displayHz = readDisplayRefreshHz()
        val attachElapsedMs = SystemClock.elapsedRealtime()
        val thread = HandlerThread("sparsh-frame-metrics").apply { start() }
        frameMetricsThread = thread
        val handler = Handler(thread.looper)
        val listener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
            if (frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            if (SystemClock.elapsedRealtime() - attachElapsedMs < 1200L) return@OnFrameMetricsAvailableListener
            val totalNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
            val swapNs = frameMetrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION).coerceAtLeast(0L)
            val appWorkMs = ((totalNs - swapNs).coerceAtLeast(1L)) / 1_000_000f
            val isJanky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val deadlineNs = frameMetrics.getMetric(FrameMetrics.DEADLINE)
                deadlineNs > 0L && totalNs > deadlineNs
            } else {
                appWorkMs > (1000f / displayHz)
            }
            val vsyncNs = frameMetrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
            val vsyncDeltaMs = if (lastVsyncNs > 0L && vsyncNs > lastVsyncNs) {
                (vsyncNs - lastVsyncNs) / 1_000_000f
            } else {
                0f
            }
            if (vsyncNs > 0L) lastVsyncNs = vsyncNs
            container.telemetry.recordFrameSample(appWorkMs, vsyncDeltaMs, displayHz, isJanky)
        }
        frameMetricsListener = listener
        window.addOnFrameMetricsAvailableListener(listener, handler)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as SparshApp).container
        val req = resolveRequestedRoute(intent)
        if (req == Routes.HW_BENCH) {
            container.settings.liveOverlayEnabled = true
            _externalRoute.value = Routes.HW_BENCH
        } else if (intent.component?.className?.endsWith("MainActivity") == true) {
            _externalRoute.value = Routes.HOME
        }
        handleSoakIntentIfPresent(intent, container)
    }

    private fun resolveRequestedRoute(intent: Intent?): String {
        val explicit = intent?.getStringExtra("startRoute")
        if (explicit == Routes.HW_BENCH) return Routes.HW_BENCH
        if (intent?.component?.className?.endsWith("HardwareBenchLauncher") == true) {
            return Routes.HW_BENCH
        }
        return Routes.HOME
    }

    private fun readDisplayRefreshHz(): Float = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.refreshRate ?: 60f
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.refreshRate ?: 60f
        }
    }.getOrDefault(60f)

    override fun onResume() {
        super.onResume()
        currentOwnerInstanceId = instanceId
    }

    override fun onStop() {
        super.onStop()
        if (currentOwnerInstanceId != instanceId) return
        val container = (application as SparshApp).container
        runCatching { container.offlineTts.stop() }
        runCatching { container.audioRecorder.release() }
        container.notifyBackgroundHardwareReleased()
        if (container.lifecycle.currentPhase == com.sparsh.app.lifecycle.MemoryPhase.PHASE_A_SENSING) {
            lifecycleScope.launch {
                if (currentOwnerInstanceId == instanceId) {
                    container.lifecycle.closePhaseA { container.releasePhaseAHardware() }
                }
            }
        } else {
            runCatching { container.releasePhaseAHardware() }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            val container = (application as SparshApp).container
            lifecycleScope.launch {
                container.coPilot.release()
            }
        }
    }

    override fun onDestroy() {
        frameMetricsListener?.let { listener ->
            runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        }
        frameMetricsListener = null
        frameMetricsThread?.quitSafely()
        frameMetricsThread = null
        if (isFinishing && currentOwnerInstanceId == instanceId) {
            val container = (application as SparshApp).container
            runCatching { container.offlineTts.shutdown() }
            runCatching { container.audioRecorder.release() }
            lifecycleScope.launch {
                if (currentOwnerInstanceId == instanceId) {
                    container.lifecycle.resetToIdle()
                }
            }
        }
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (captureVolumeKeysForExam && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if ((event?.repeatCount ?: 0) == 0) {
                _volumeResponses.tryEmit(keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (captureVolumeKeysForExam && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun handleSoakIntentIfPresent(intent: Intent?, container: AppContainer) {
        val autoRun = intent?.getBooleanExtra("soakAutoRun", false) == true
        if (!autoRun || !soakStarted.compareAndSet(false, true)) return
        val loopIndex = intent.getIntExtra("soakLoop", 1)
        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                val res = container.soakRunner.runSingleCycle(loopIndex)
                res.onFailure { err ->
                    Log.e("SparshSoak", "LOOP_FAILED $loopIndex: ${err.message}", err)
                }
            }
        }
    }
}
