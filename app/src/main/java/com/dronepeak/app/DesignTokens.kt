package com.dronepeak.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Single source for the controller UI's look, shared by the dashboard and the
 * activation screen. Colour is spent only on meaning: [Mint] is FCC, [Sky] is the
 * link/online state, [Amber] is "update available", [Coral] is destructive or error.
 * Surfaces separate by tonal step, not by glow or gradient — the screen is read
 * outdoors, in glare, so contrast between steps matters more than ornament.
 */
internal object DP {
    val Night = Color(0xFF0A0E11)
    val Surface = Color(0xFF141C23)
    val Raised = Color(0xFF1F2A33)
    val Hairline = Color(0xFF2B3944)
    val Ink = Color(0xFFEEF3F5)
    val Muted = Color(0xFF9FB0BA)
    val Sky = Color(0xFF5CC8FF)
    val Mint = Color(0xFF4FE3A3)
    val Amber = Color(0xFFFFC857)
    val Coral = Color(0xFFFF7A85)

    /** Cellular (4G) accent; distinct from link-blue so the tool reads as its own thing. */
    val Violet = Color(0xFFA78BFF)

    /** Containers (cards, dialogs). */
    val PanelShape = RoundedCornerShape(20.dp)

    /** Anything pressable or inset inside a container. */
    val ControlShape = RoundedCornerShape(12.dp)
}
