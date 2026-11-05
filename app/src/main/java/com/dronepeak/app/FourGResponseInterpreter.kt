package com.dronepeak.app

/**
 * Full aircraft serials accepted by the targeted 4G request.
 *
 * The WLM resolves the payload's target serial through its own peer list, so
 * a short WA/WM model code is not enough. Only the printed 1581… serial is
 * accepted, and only after normalising to upper case.
 */
internal object FourGSerial {
    val FULL_SERIAL_PATTERN = Regex("^1581[0-9A-Z]{12,18}$")

    /** Returns the normalised serial, or null when [raw] is not a full 1581… serial. */
    fun normalize(raw: String): String? {
        val value = raw.trim().uppercase()
        return value.takeIf { FULL_SERIAL_PATTERN.matches(it) }
    }
}

/**
 * Turns the controller's reply to the targeted `0x51:0x1A` request into a
 * message the user can act on.
 *
 * The reply payload is three status bytes in the shipped firmware:
 *   `00 00 00` — accepted
 *   `03 03 03` — refused: the LTE link/dongle is not available
 *   `09 09 09` — invalid request
 * Any other reply (or no reply at all) is reported verbatim; it is never
 * treated as proof that 4G was activated.
 */
internal object FourGResponseInterpreter {

    fun describe(payload: ByteArray?): String = when {
        payload == null ->
            "Frame written, but no response within the read window — 4G status is unknown. " +
                "The DUSS router may not route the reply to this app."

        payload.isEmpty() ->
            "The controller returned an empty 4G response. The protocol may have changed; " +
                "please report this result."

        payload.size >= 3 && payload[0] == 0.toByte() &&
            payload[1] == 0.toByte() && payload[2] == 0.toByte() ->
            "4G switch request ACCEPTED by the controller. Check the 4G status on the aircraft."

        payload.size >= 3 && payload[0] == 3.toByte() &&
            payload[1] == 3.toByte() && payload[2] == 3.toByte() ->
            "4G switch REFUSED by the controller: the LTE link is not available yet. " +
                "Pair and activate the Cellular Dongle 2 first, then retry."

        payload.size >= 3 && payload[0] == 9.toByte() &&
            payload[1] == 9.toByte() && payload[2] == 9.toByte() ->
            "4G request rejected as invalid by the controller. Please report this response."

        else ->
            "4G request answered: ${payload.joinToString(" ") { "%02x".format(it) }}. " +
                "Check the 4G status on the aircraft."
    }
}
