package com.car.dockbar.vehicle

import android.content.Context
import com.car.dockbar.util.Logx
import java.lang.reflect.Method

/**
 * ISensor 传感器反射桥，与 ICarFunction 车控接口相互独立。
 * 连续量通过 getSensorLatestValue 读取，事件量通过 getSensorEvent 读取。
 * 信号编号参考《Dock桌面关系与车辆信号研究报告》5.3.4／5.3.5／5.3.7：
 * 车内／车外温度为 0x100c00／0x100b00，点火状态为 0x200100，
 * 车内／车外 PM2.5 等级为 0x202200／0x202100；静态编号不证明车型支持。
 * 本模块仅获取传感器管理器并读取上述两类值，不调用 Customize 接口。
 * 读取异常和无效哨兵值返回 null；未就绪的缓存可能返回 0.0f，同样按无数据处理。
 */
object SensorBridge {

    // 传感器 ID（ISensor 常量，反射期不依赖厂商类）
    const val AQI_INDOOR = 0x100500       // 车内空气质量指数
    const val AQI_AMBIENT = 0x100400      // 车外空气质量指数
    const val TEMP_INDOOR = 0x100c00      // 车内实际温度
    const val TEMP_AMBIENT = 0x100b00     // 车外环境温度

    // PM2.5 连续量（μg/m³）—— AQI 通道在本车返回 Float.MAX_VALUE 时的备选
    const val PM25_INDOOR = 0x100300      // 车内 PM2.5
    const val PM25_AMBIENT = 0x100200     // 车外 PM2.5

    // 事件量通过 getSensorEvent 读取，与连续量接口分开。
    /** 点火状态：OFF / ACC / ON / START */
    const val IGNITION_STATE = 0x200100
    /** 档位 */
    const val GEAR = 0x200200
    /** 手刹 / EPB */
    const val HANDBRAKE_STATE = 0x200300
    /** 日夜模式 */
    const val DAY_NIGHT = 0x201000
    /** 车外 PM2.5 等级（事件量） */
    const val PM25_LEVEL_AMBIENT = 0x202100
    /** 车内 PM2.5 等级（事件量） */
    const val PM25_LEVEL_INDOOR = 0x202200
    /** 车内 PM2.5 传感器状态（事件量） */
    const val PM25_STATE_INDOOR = 0x202700

    /** 点火状态枚举（与厂商常量一致） */
    object Ignition {
        const val OFF = 0
        const val ACC = 1
        const val ON = 2
        const val START = 3
        fun label(v: Int): String = when (v) {
            OFF -> "熄火"
            ACC -> "ACC"
            ON -> "点火"
            START -> "启动中"
            else -> "未知($v)"
        }
    }

    private var sensorMgr: Any? = null
    private var latestMethod: Method? = null
    /** 事件量读取方法 getSensorEvent(int) → int。 */
    private var eventMethod: Method? = null

    val isReady: Boolean get() = sensorMgr != null && latestMethod != null

    /** 从当前 ICar 会话获取 ISensor；未就绪时返回 false，后续调用可重新初始化。 */
    @Synchronized
    fun init(ctx: Context): Boolean {
        if (isReady) return true
        val car = VehicleBridge.carInstance() ?: return false   // 车控未连接：不标记 inited，下次再试
        runCatching {
            val sm = car.javaClass.methods
                .firstOrNull { it.name == "getSensorManager" && it.parameterTypes.isEmpty() }
                ?.invoke(car) ?: return false
            sensorMgr = sm
            latestMethod = sm.javaClass.methods.firstOrNull {
                it.name == "getSensorLatestValue" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            // 事件量接口用于点火状态、档位和 PM2.5 等级等信号。
            eventMethod = sm.javaClass.methods.firstOrNull {
                it.name == "getSensorEvent" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            Logx.d("SensorBridge：getSensorLatestValue=${latestMethod != null} getSensorEvent=${eventMethod != null}")
        }.onFailure { Logx.d("SensorBridge：初始化失败 ${it.javaClass.simpleName} ${it.message}") }
        if (isReady) {
            Logx.d("SensorBridge：就绪（ISensor.getSensorLatestValue）")
            // 首次就绪时把各信号读一遍打进日志，用于核对真车数值。
            // ★ 连同 PM2.5 一起探：AQI 在本车可能无数据，要看备选通道有没有值。
            for (id in intArrayOf(
                AQI_INDOOR, AQI_AMBIENT, TEMP_INDOOR, TEMP_AMBIENT,
                PM25_INDOOR, PM25_AMBIENT
            )) {
                Logx.d("SensorBridge 探测(连续量) 0x${id.toString(16)} = ${readFloat(id)}")
            }
            // 就绪时读取事件量，供日志核对点火状态、档位和 PM2.5 等级。
            for (id in intArrayOf(
                IGNITION_STATE, GEAR, HANDBRAKE_STATE, DAY_NIGHT,
                PM25_LEVEL_AMBIENT, PM25_LEVEL_INDOOR, PM25_STATE_INDOOR
            )) {
                val v = readEvent(id)
                val extra = if (id == IGNITION_STATE && v != null) "（${Ignition.label(v)}）" else ""
                Logx.d("SensorBridge 探测(事件量) 0x${id.toString(16)} = $v$extra")
            }
        }
        return isReady
    }

    /**
     * 读取连续量；未就绪、异常、0、NaN、无穷值及 Float.MAX_VALUE 返回 null。
     * CX11 2026-10-20 18:01 日志中，AQI 通道 0x100500／0x100400 返回 Float.MAX_VALUE，
     * 而舱温 0x100c00 返回 26.7；该观测仅代表对应车辆会话。
     */
    fun readFloat(sensorId: Int): Float? {
        val m = latestMethod ?: return null
        val s = sensorMgr ?: return null
        return runCatching {
            val r = m.invoke(s, sensorId) as? Float
            if (r == null || r == 0.0f) return@runCatching null
            if (r.isNaN() || r.isInfinite()) return@runCatching null
            if (r >= Float.MAX_VALUE) return@runCatching null
            r
        }.getOrElse {
            Logx.d("SensorBridge 读 0x${sensorId.toString(16)} 失败：${it.message}")
            null
        }
    }

    /** 通过 getSensorEvent 读取事件量；未就绪、异常、-1 或 Int.MAX_VALUE 返回 null。 */
    fun readEvent(sensorId: Int): Int? {
        val m = eventMethod ?: return null
        val s = sensorMgr ?: return null
        return runCatching {
            val r = m.invoke(s, sensorId) as? Int ?: return@runCatching null
            // 无效哨兵：厂商用 -1 / 0x7fffffff 表示无数据
            if (r == -1 || r == Int.MAX_VALUE || r == 0x7fffffff) return@runCatching null
            r
        }.getOrElse {
            Logx.d("SensorBridge 读事件 0x${sensorId.toString(16)} 失败：${it.message}")
            null
        }
    }

    /** 当前点火状态；无数据返回 null，文字描述见 [Ignition.label]。 */
    fun readIgnitionState(): Int? = readEvent(IGNITION_STATE)

    /**
     * 依次读取 PM2.5 事件等级、连续量 AQI 和连续量 PM2.5，首个有效值与单位一起返回。
     * 均无数据时返回 null，由调用方显示 `--`。
     */
    fun readAirQuality(indoor: Boolean): Pair<Float, String>? {
        // ① 事件量通道：PM2.5 等级（本车真实可用的通道）
        val lvl = readEvent(if (indoor) PM25_LEVEL_INDOOR else PM25_LEVEL_AMBIENT)
        if (lvl != null) return lvl.toFloat() to "PM2.5等级"
        // ② 连续量 AQI
        val aqi = readFloat(if (indoor) AQI_INDOOR else AQI_AMBIENT)
        if (aqi != null) return aqi to "AQI"
        // ③ 连续量 PM2.5
        val pm = readFloat(if (indoor) PM25_INDOOR else PM25_AMBIENT)
        if (pm != null) return pm to "PM2.5"
        return null
    }

    /**
     * 只读扫描连续量 ID 0x100000..0x200000，步长 0x100，用于收集车型信号候选。
     * 单个命中值只能说明该 ID 可读，信号含义需结合车型资料及多次观测核实。
     */
    fun scanSensors(): String {
        if (latestMethod == null || sensorMgr == null) {
            return "ISensor 未就绪，无法扫描（需要先打开温度弹窗触发 init）"
        }
        val t0 = android.os.SystemClock.elapsedRealtime()
        val hits = mutableListOf<String>()
        var tried = 0
        // ISensor 的 ID 空间：观察已知值 0x100200~0x100c00，扫 0x100000..0x200000
        var id = 0x100000
        while (id <= 0x200000) {
            tried++
            val v = runCatching { latestMethod!!.invoke(sensorMgr, id) as? Float }.getOrNull()
            if (v != null && !v.isNaN() && !v.isInfinite() && v < Float.MAX_VALUE && v != 0.0f) {
                hits.add("0x%06X = %s".format(id, if (v > 1000f) "%.0f".format(v) else "%.2f".format(v)))
            }
            id += 0x100
            if (hits.size > 200) break
        }
        val ms = android.os.SystemClock.elapsedRealtime() - t0
        return buildString {
            append("===== ISensor 通道扫描 =====\n")
            append("范围 0x100000..0x200000 步长 0x100，共 ").append(tried)
                .append(" 次，耗时 ").append(ms).append("ms\n\n")
            if (hits.isEmpty()) {
                append("★ 没有命中（全是 null / 0 / Float.MAX）\n")
            } else {
                append("命中 ").append(hits.size).append(" 条：\n")
                hits.forEach { append("  ").append(it).append('\n') }
            }
            append("\n判读：\n")
            append(" · 值在 0~500 且恒定的 → 空气质量（AQI）\n")
            append(" · 值在 0~150 的 → PM2.5\n")
            append(" · 值在 -40~85 的 → 温度\n")
            append(" · 值在 0~100% 且随门窗变化的 → 湿度\n")
            append("============================\n")
        }
    }

    /** 空气质量诊断使用的连续量扫描入口，扫描范围见 [scanSensors]。 */
    fun scanAirQuality(): String = scanSensors()
}
