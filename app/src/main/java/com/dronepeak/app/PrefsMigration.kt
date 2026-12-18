package com.dronepeak.app

import android.content.Context
import android.content.SharedPreferences

/**
 * One-time migration of hardware preferences from the pre-v1.6.3 "dronepeak"
 * SharedPreferences file to the core's "freefcc" file.
 *
 * The core reads its preferences from the "freefcc" file (FccViewModel.kt,
 * FccKeepaliveService.kt). Our pre-v1.6.3 fork had renamed that file to
 * "dronepeak"; the v1.6.3 merge restored the core verbatim, so the file name
 * went back to "freefcc" while the key names stayed identical. Without this
 * migration every user updating from versionCode 44 silently loses their
 * settings — exactly the "merge silently dropped a behaviour" regression
 * class this repo tracks. The values at stake: `auto_fcc`,
 * `keepalive_running`, `manual_aircraft_sn`, `aircraft_serial`,
 * `last_update_check`.
 *
 * DronePeak-owned keys stay in "dronepeak" (`language`, `drone_model`) and are
 * deliberately NOT migrated. Activation state lives in a separate
 * "dronepeak_activation" file and must never be touched here: the TOTP gate
 * forces re-activation on the 44 → 45 update via Totp savedVersion, and
 * migrating activation state would bypass that.
 *
 * [run] is called from [DronePeakApp.onCreate], which executes before every
 * other component in the process (manifest receivers included), so no reader
 * can observe the pre-migration state.
 */
internal object PrefsMigration {
    private const val OLD_PREFS = "dronepeak"
    private const val NEW_PREFS = "freefcc"

    /** Keys read by the core from "freefcc" that the pre-v1.6.3 app wrote to "dronepeak". */
    private val MOVED_KEYS = listOf(
        "auto_fcc",
        "keepalive_running",
        "manual_aircraft_sn",
        "aircraft_serial",
        "last_update_check",
    )

    /**
     * Pure decision: which (key, value) pairs to copy from the old file to
     * the new one. A key is copied only when the new file does not already
     * hold it — a value written by the new version wins over a stale old one,
     * so a re-run after a partial migration is idempotent. A key the old file
     * does not hold (or holds as null) is skipped. Values keep their original
     * types (String / Boolean / Long); only [run] writes them back.
     */
    fun entriesToCopy(old: Map<String, Any?>, newKeys: Set<String>): List<Pair<String, Any?>> =
        MOVED_KEYS.filter { it !in newKeys && old[it] != null }.map { it to old.getValue(it) }

    /** Copies the selected entries, then removes them from the old file. */
    fun run(context: Context) {
        val oldPrefs = context.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
        val newPrefs = context.getSharedPreferences(NEW_PREFS, Context.MODE_PRIVATE)
        val toCopy = entriesToCopy(oldPrefs.all, newPrefs.all.keys)
        if (toCopy.isEmpty()) return

        // commit(), not apply(): a manifest receiver (ActivationGateReceiver)
        // may read the keepalive flag right after Application.onCreate, and a
        // process death before an async disk write would silently undo the
        // migration while the old keys are already gone.
        val newEditor = newPrefs.edit()
        toCopy.forEach { (key, value) -> newEditor.putAny(key, value) }
        newEditor.commit()

        // Remove only what was copied: non-migrated keys (language,
        // drone_model) must survive in "dronepeak".
        val oldEditor = oldPrefs.edit()
        toCopy.forEach { (key, _) -> oldEditor.remove(key) }
        oldEditor.commit()
    }

    private fun SharedPreferences.Editor.putAny(key: String, value: Any?): SharedPreferences.Editor =
        when (value) {
            is String -> putString(key, value)
            is Boolean -> putBoolean(key, value)
            is Long -> putLong(key, value)
            is Int -> putInt(key, value)
            is Float -> putFloat(key, value)
            is Set<*> -> @Suppress("UNCHECKED_CAST") (value as Set<String>).let { putStringSet(key, it) }
            else -> this
        }
}
