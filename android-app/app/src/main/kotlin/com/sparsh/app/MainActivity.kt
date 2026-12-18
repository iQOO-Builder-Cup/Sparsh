package com.sparsh.app

import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.sparsh.app.ui.SparshNavHost
import com.sparsh.app.ui.theme.SparshTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    private val _volumeResponses = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    val volumeResponses = _volumeResponses.asSharedFlow()

    @Volatile
    var captureVolumeKeysForExam: Boolean = false

    private val soakStarted = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SparshApp).container

        lifecycleScope.launch {
            while (isActive) {
                container.telemetry.refreshSystemMetrics()
                delay(500L)
            }
        }

        handleSoakIntentIfPresent(intent, container)

        setContent {
            val daylight by container.settings.daylightThemeFlow.collectAsState()
            SparshTheme(daylight = daylight) {
                SparshNavHost(
                    container = container,
                    volumeResponses = volumeResponses,
                    onBindVolumeCapture = { active -> captureVolumeKeysForExam = active }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val container = (application as SparshApp).container
        handleSoakIntentIfPresent(intent, container)
    }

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
