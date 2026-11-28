package com.dronepeak.app

import android.content.Context
import androidx.annotation.DrawableRes

/**
 * Aircraft picture shown on the Control page.
 *
 * This is a presentation choice made by the user, never a detection result: the controller
 * does not tell the app which aircraft is linked, and a full factory serial carries no model
 * code. So the picture is picked by hand, stored under its own preference key, and has no
 * path into [FccViewModel] or [HardwareLock]. An unknown or removed id falls back to
 * [GENERIC], so a stale preference can never leave the screen without an image.
 */
internal enum class DroneModel(val id: String, val label: String, @DrawableRes val image: Int) {
    GENERIC("generic", "", R.drawable.drone_hero),
    MINI_4_PRO("mini_4_pro", "Mini 4 Pro", R.drawable.dji_mini_4_pro),
    MINI_5_PRO("mini_5", "Mini 5", R.drawable.mini_5),
    AIR_3S("air_3s", "Air 3S", R.drawable.dji_air_3s),
    MAVIC_4_PRO("mavic_4_pro", "Mavic 4 Pro", R.drawable.dji_mavic_4_pro);

    companion object {
        fun fromId(id: String?): DroneModel = entries.firstOrNull { it.id == id } ?: GENERIC
    }
}

internal object DroneModelStore {
    private const val PREFS = "dronepeak"
    private const val KEY = "drone_model"

    fun get(context: Context): DroneModel =
        DroneModel.fromId(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun set(context: Context, model: DroneModel) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, model.id).apply()
    }
}
