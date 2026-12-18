package com.sparsh.app

import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineNetworkInstrumentedTest {

    @Test
    fun manifestContainsZeroNetworkOrCameraPermissions(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.getPackageInfo(
                ctx.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        }
        val perms = info.requestedPermissions?.toSet() ?: emptySet()
        assertFalse("INTERNET must be absent", "android.permission.INTERNET" in perms)
        assertFalse("ACCESS_NETWORK_STATE must be absent", "android.permission.ACCESS_NETWORK_STATE" in perms)
        assertFalse("ACCESS_WIFI_STATE must be absent", "android.permission.ACCESS_WIFI_STATE" in perms)
        assertFalse("CAMERA must be absent in Sparsh Core", "android.permission.CAMERA" in perms)
    }

    @Test
    fun telemetryZeroBytesTxRx(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val bus = TelemetryBus(ctx)
        bus.refreshSystemMetrics()
        val snap = bus.state.value
        assertEquals(0L, snap.sessionTxBytes)
        assertEquals(0L, snap.sessionRxBytes)
    }
}
