package com.car.dockbar.vehicle

/** Pure trigger bookkeeping; no Android APIs or vehicle writes. Unknown signals never reset episodes. */
internal class AutomaticComfort {
    private var ignition: Int? = null
    private var enabled = false
    private var smartAutoHoldEnabled = false
    private val attempts = mutableMapOf<String, Int>()
    private val nextAttempt = mutableMapOf<String, Long>()
    private val finished = mutableSetOf<String>()

    /**
     * 同一个开关同时驱动两个 episode：
     *  - `drive`：D 档 → 外循环
     *  - `park`：P 档 → 内循环
     *
     * Smart Auto Hold 独立开关驱动另外两个 episode：
     *  - `ah_reverse`：R 档 → 关闭 Auto Hold
     *  - `ah_drive`：D 档且车速 > 15 km/h → 开启 Auto Hold
     *
     * 每个 episode 只在**进入对应挡位的那一次**有效：
     *  - 开关从关变开 → 对应 episode 重置（开启瞬间所在挡位可立即处理一次）
     *  - 挡位离开某档 → 该档 episode 重置（下次回到该档重新获得一次机会）
     *  - 停留在该挡位不动 → episode 保持已完成为止，**不会反复切换**
     */
    fun observe(ignition: Int?, gear: Int?, enabled: Boolean, smartAutoHold: Boolean = false) {
        if (ignition != null) {
            val wasOn = this.ignition == 2 || this.ignition == 3
            val on = ignition == 2 || ignition == 3
            if (on && !wasOn) resetSeats()
            this.ignition = ignition
        }
        val justEnabled = !this.enabled && enabled
        if (!enabled || justEnabled || (gear != null && gear != DRIVE)) reset("drive")
        if (!enabled || justEnabled || (gear != null && gear != PARK)) reset("park")
        this.enabled = enabled

        val justSmartAh = !this.smartAutoHoldEnabled && smartAutoHold
        if (!smartAutoHold || justSmartAh || (gear != null && gear != REVERSE)) reset("ah_reverse")
        if (!smartAutoHold || justSmartAh || (gear != null && !isForwardGear(gear))) reset("ah_drive")
        this.smartAutoHoldEnabled = smartAutoHold
    }

    fun ignitionOn() = ignition == 2 || ignition == 3
    fun inDrive(currentGear: Int?) = enabled && currentGear == DRIVE
    fun inPark(currentGear: Int?) = enabled && currentGear == PARK
    fun inReverseForAutoHold(currentGear: Int?) = smartAutoHoldEnabled && currentGear == REVERSE
    fun inDriveForAutoHold(currentGear: Int?) = smartAutoHoldEnabled && isForwardGear(currentGear)

    private fun isForwardGear(gear: Int?): Boolean =
        gear != null && (gear == DRIVE || gear in 0x200201..0x20020a)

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
        const val PARK = 0x200230
        const val REVERSE = 0x200240
        const val MAX_ATTEMPTS = 3
        const val RETRY_MS = 10_000L
    }
}
