package com.dronepeak.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Boot / package-replace gate for the upstream keepalive autostart.
 *
 * Upstream v1.6.3's BootReceiver restarts [FccKeepaliveService] after a
 * reboot (or an in-app update, MY_PACKAGE_REPLACED) whenever the persistent
 * keepalive flag is set. DronePeak must not run any hardware operation
 * before the TOTP activation gate opens, and the upstream BootReceiver is a
 * core (upstream-verbatim) file that cannot carry that check — so the
 * manifest registers this receiver instead of it, and the core BootReceiver
 * stays present but unregistered.
 *
 * The gate also covers re-activation on update: after MY_PACKAGE_REPLACED
 * the stored activation version no longer matches [BuildConfig.VERSION_CODE],
 * [ActivationManager.isActivated] returns false, and the keepalive autostart
 * stays blocked until the user re-enters a code — the same rule the UI
 * applies. A plain reboot keeps the stored version, so an activated install
 * restarts its keepalive exactly like upstream.
 */
class ActivationGateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        // BOOT_COMPLETED: the device rebooted. MY_PACKAGE_REPLACED: an in-app
        // update replaced the app, which kills the running keepalive.
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        if (!ActivationManager.isActivated(context)) return

        if (FccKeepaliveService.isRunningFlagSet(context)) {
            FccKeepaliveService.start(context)
        }
    }
}
