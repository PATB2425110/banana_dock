package com.car.dockbar.vehicle

/** Pure trigger bookkeeping; no Android APIs or vehicle writes. Unknown signals never reset episodes. */
internal class AutomaticComfort {
    private var ignition: Int? = null
    private var driveEnabled = false
    private val attempts = mutableMapOf<String, Int>()
    private val nextAttempt = mutableMapOf<String, Long>()
    private val finished = mutableSetOf<String>()

    fun observe(ignition: Int?, gear: Int?, enabled: Boolean) {
        if (ignition != null) {
            val wasOn = this.ignition == 2 || this.ignition == 3
            val on = ignition == 2 || ignition == 3
            if (on && !wasOn) resetSeats()
            this.ignition = ignition
        }
        if (!enabled || (!driveEnabled && enabled) || (gear != null && gear != DRIVE)) reset("drive")
        driveEnabled = enabled
    }

    fun ignitionOn() = ignition == 2 || ignition == 3
    fun inDrive(currentGear: Int?) = driveEnabled && currentGear == DRIVE

    fun due(key: String, now: Long): Boolean = key !in finished &&
        (attempts[key] ?: 0) < MAX_ATTEMPTS && now >= (nextAttempt[key] ?: 0L)

    fun complete(key: String) { finished.add(key) }
    fun attempted(key: String, now: Long, success: Boolean): Int {
        val count = (attempts[key] ?: 0) + 1
        attempts[key] = count
        nextAttempt[key] = now + RETRY_MS
        if (success) complete(key)
        return count
    }
    private fun reset(key: String) { attempts.remove(key); nextAttempt.remove(key); finished.remove(key) }
    private fun resetSeats() { listOf("vent", "heat_driver", "heat_passenger").forEach { reset(it) } }

    companion object {
        const val DRIVE = 0x200220
        const val MAX_ATTEMPTS = 3
        const val RETRY_MS = 10_000L
    }
}
