package com.dronepeak.app

import android.app.Application

class DronePeakApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before anything else: no component (receiver included) may read the
        // core prefs before the pre-v1.6.3 namespace migration has run.
        PrefsMigration.run(this)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { UpdateDiagnostics.recordUnhandledException(this, throwable) }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
