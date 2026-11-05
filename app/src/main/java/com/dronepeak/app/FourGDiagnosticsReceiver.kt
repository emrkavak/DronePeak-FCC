package com.dronepeak.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs the read-only 4G diagnostics from adb, without touching the UI:
 *
 *   adb shell am broadcast -a com.dronepeak.app.DIAGNOSE_4G \
 *       -n com.dronepeak.app/.FourGDiagnosticsReceiver
 *
 * The report is written to the app-specific external files directory so it
 * can be pulled with:
 *
 *   adb pull /sdcard/Android/data/com.dronepeak.app/files/diagnostics/
 *
 * This receiver never sends an activation frame; it only probes sockets.
 */
class FourGDiagnosticsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return

        val pendingResult = goAsync()
        Thread {
            try {
                val report = FourGDiagnostics.run()
                val dir = File(
                    context.getExternalFilesDir(null) ?: context.filesDir,
                    "diagnostics"
                ).apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val file = File(dir, "4g-$stamp.txt")
                file.writeText(report.text)
                Log.i(TAG, "4G diagnostics written to ${file.absolutePath}")
            } catch (e: Exception) {
                Log.e(TAG, "4G diagnostics failed: ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION = "com.dronepeak.app.DIAGNOSE_4G"
        private const val TAG = "DronePeak-4G"
    }
}
