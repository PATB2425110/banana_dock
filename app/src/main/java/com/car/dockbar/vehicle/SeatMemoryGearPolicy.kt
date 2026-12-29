package com.car.dockbar.vehicle

import java.util.concurrent.atomic.AtomicInteger

/**
 * 记忆座椅切换 P 档前置校验规则：
 * - 实车模式下仅处于 P 档（0x200230）才允许切换记忆座椅；非 P 档或读不到档位（null）一律安全拦截；
 * - 模拟模式下放行，便于无车机环境调试 UI；
 * - 座椅弹窗打开期间以 250ms 间隔后台轻量轮询档位，弹窗关闭即停。
 */
internal object SeatMemoryGearPolicy {
    const val PARK_ONLY_HINT = "请在P档时进行调节"
    const val POPUP_POLL_INTERVAL_MS = 250L

    fun canAdjust(rawGear: Int?, simulate: Boolean): Boolean =
        simulate || rawGear == AutomaticComfort.PARK

    /** 轮询会话令牌：快速 hide() → show() 时阻止旧线程写入过期档位或重复投递轮询任务 */
    class PollGate {
        private val generation = AtomicInteger(0)

        @Volatile
        private var active: Boolean = false

        fun startNewSession(): Int {
            val token = generation.incrementAndGet()
            active = true
            return token
        }

        fun stop() {
            active = false
            generation.incrementAndGet()
        }

        fun isActive(token: Int): Boolean = active && generation.get() == token
    }
}
