package dev.jmakovicka.fintozzi.data.scheduled

/**
 * Codec for Financisto's `Transaction.notificationOptions` wire string (`<sound>;<vibration>;<led>;`).
 *
 * On modern Android, notification channels govern sound, vibration, and lights globally, so Fintozzi
 * exposes a single "Notify when executed" toggle while preserving Financisto's exact `;OFF;OFF;`
 * wire representation (and any legacy custom non-OFF string) for lossless `.backup` round-trips.
 */
object ScheduledNotificationOptions {

    const val OFF_WIRE_VALUE = ";OFF;OFF;"

    fun isOff(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val parts = raw.split(';')
        if (parts.size < 3) return false
        val sound = parts[0].trim()
        val vibration = parts[1].trim()
        val led = parts[2].trim()
        return sound.isEmpty() &&
            vibration.equals("OFF", ignoreCase = true) &&
            led.equals("OFF", ignoreCase = true)
    }

    fun isEnabled(raw: String?): Boolean = !isOff(raw)

    /**
     * Resolves the wire value to persist for [enabled]:
     * - `false` -> [OFF_WIRE_VALUE]
     * - `true` -> preserves [originalRaw] if it was already an enabled/custom legacy string,
     *   otherwise `null` (default notification).
     */
    fun resolveForSave(enabled: Boolean, originalRaw: String?): String? =
        if (!enabled) {
            OFF_WIRE_VALUE
        } else {
            originalRaw?.takeIf { it.isNotBlank() && !isOff(it) }
        }
}
