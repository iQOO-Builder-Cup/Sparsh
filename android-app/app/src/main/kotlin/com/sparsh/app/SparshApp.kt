package com.sparsh.app

import android.app.Application
import android.os.SystemClock

class SparshApp : Application() {
    val appCreateElapsedMs: Long = SystemClock.elapsedRealtime()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
