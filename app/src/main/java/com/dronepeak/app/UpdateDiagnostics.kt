package com.dronepeak.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persists a compact crash trail so RC 2 diagnostics do not depend on ADB
 * access. The APK download/install trail this object used to keep moved
 * into the upstream core flow (FccViewModel.installUpdate), which reports
 * through the activity log instead.
 */
object UpdateDiagnostics {
    private const val LOG_FILE = "update_diagnostics.log"
    private const val MAX_LINES = 80

    @Synchronized
    fun record(context: Context, event: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val file = File(context.filesDir, LOG_FILE)
        val lines = (if (file.isFile) file.readLines() else emptyList()) + "[$timestamp] $event"
        file.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
    }

    fun recordUnhandledException(context: Context, throwable: Throwable) {
        val detail = throwable.stackTraceToString().lineSequence().take(24).joinToString("\n")
        record(context, "UNCAUGHT_EXCEPTION ${throwable.javaClass.simpleName}\n$detail")
    }
}
