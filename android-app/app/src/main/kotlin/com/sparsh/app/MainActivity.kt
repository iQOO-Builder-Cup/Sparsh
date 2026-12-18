package com.sparsh.app

import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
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

class MainActivity : ComponentActivity() {

    private val _volumeResponses = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    val volumeResponses = _volumeResponses.asSharedFlow()

    private val _externalRoute = MutableStateFlow<String?>(null)

    @Volatile
    var captureVolumeKeysForExam: Boolean = false

    private val soakStarted = AtomicBoolean(false)
    private val firstFrameRecorded = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val sparshApp = application as SparshApp
        val container = sparshApp.container

        val initialRoute = resolveRequestedRoute(intent)
        if (initialRoute == Routes.HW_BENCH && !container.settings.liveOverlayEnabled) {
            container.settings.liveOverlayEnabled = true
        }

        lifecycleScope.launch {
            while (isActive) {
                container.telemetry.refreshSystemMetrics()
                delay(500L)
            }
        }

        handleSoakIntentIfPresent(intent, container)

        setContent {
            val daylight by container.settings.daylightThemeFlow.collectAsState()
            val externalRoute by _externalRoute.collectAsState()

            // Zero-alloc live UI frame timing sampler + cold-start marker
            LaunchedEffect(Unit) {
                var prevNs = 0L
                val maxRefreshHz = readDisplayRefreshHz()
                while (isActive) {
                    withFrameNanos { frameNs ->
                        if (firstFrameRecorded.compareAndSet(false, true)) {
                            val coldMs = (SystemClock.elapsedRealtime() - sparshApp.appCreateElapsedMs).coerceAtLeast(1L)
                            container.telemetry.recordColdStartMs(coldMs)
                            runCatching { reportFullyDrawn() }
                        }
                        if (prevNs != 0L) {
                            val deltaMs = (frameNs - prevNs) / 1_000_000f
                            container.telemetry.recordFrameDeltaMs(deltaMs, maxRefreshHz)
                        }
                        prevNs = frameNs
                    }
                }
            }

            SparshTheme(daylight = daylight) {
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

    override fun onStop() {
        super.onStop()
        val container = (application as SparshApp).container
        runCatching { container.offlineTts.stop() }
        runCatching { container.audioRecorder.release() }
        if (container.lifecycle.currentPhase == com.sparsh.app.lifecycle.MemoryPhase.PHASE_A_SENSING) {
            lifecycleScope.launch {
                container.lifecycle.closePhaseA { container.releasePhaseAHardware() }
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
        if (isFinishing) {
            val container = (application as SparshApp).container
            runCatching { container.offlineTts.shutdown() }
            runCatching { container.audioRecorder.release() }
            lifecycleScope.launch {
                container.lifecycle.resetToIdle()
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
