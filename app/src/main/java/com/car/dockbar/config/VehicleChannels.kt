package com.car.dockbar.config

import android.content.Context
import com.car.dockbar.util.Prefs

/**
 * 车控通道配置：默认功能号、区域、值域及说明。
 *
 * [VehicleChannels.ALL] 定义默认通道；[VehicleChannels.funcOf] 和 [VehicleChannels.zoneOf]
 * 读取用户覆盖值，内外循环固定使用全局区。协议编码由车控读写模块处理。
 * 默认映射参考 oneOS_Dock 静态分析，接口支持状态与实际车辆效果需当前设备证据。
 */
data class VehicleChannel(
    val key: String,
    val label: String,
    /** 默认 functionId（-1 表示未接入） */
    val defFunc: Int,
    /** 默认 zone */
    val defZone: Int,
    /** 配置值下限 */
    val valueMin: Int,
    /** 配置值上限 */
    val valueMax: Int,
    val note: String = ""
)

object VehicleChannels {

    /** 风量与风向的默认区域，来源为 oneOS_Dock 静态分析。 */
    const val ZONE_DRIVER = 0x8

    /** 内外循环固定使用整车级区域，与 oneOS_Dock 的 CycleModeSignal 区域一致。 */
    const val ZONE_RECIRC = -2147483648   // 0x80000000（整车级，与系统 Dock 一致）

    /** 整车级 area（ZONE_ALL）—— 前挡 / ECO / 双温 / 空调电源都用它 */
    const val ZONE_GLOBAL = -2147483648   // 0x80000000

    /** 风量 / 风向的副驾 zone（部分车型用；本机风量只有主驾一个区） */
    const val ZONE_PASSENGER = 0x10

    /**
     * 温度和座椅使用 VehicleAreaSeat 位掩码：1=前左、4=前右、0x10=后左、0x40=后右。
     * 这套区域定义与风量、风向的 0x8/0x10 不同。
     */
    const val ZONE_TEMP_DRIVER = 1
    const val ZONE_TEMP_PASSENGER = 4

    /** 座椅（通风 / 加热 / 按摩）与温度同一套区掩码：1=主驾 4=副驾 */
    const val ZONE_SEAT_DRIVER = ZONE_TEMP_DRIVER
    const val ZONE_SEAT_PASSENGER = ZONE_TEMP_PASSENGER

    // =====================================================================
    // functionId 来源
    //  - 全部来自 oneOS_Dock.apk 反编译的 VehicleSignalManager 稀疏表
    //    （0x10020100 → HVAC_FAN_SPEED 等），与 IHvac.HVAC_FUNC_* 等价
    // =====================================================================

    // ---- 风量 ----
    const val FUNC_FAN_MANUAL = 0x10020100      // HVAC_FUNC_FAN_SPEED
    const val FUNC_FAN_AUTO = 0x10020200        // HVAC_FUNC_AUTO_FAN_SETTING

    // ---- 空调 ----
    const val FUNC_TEMP = 0x10060100            // HVAC_FUNC_TEMP（float ℃）
    const val FUNC_TEMP_MAX = 0x10060200        // HVAC_FUNC_TEMP_MAX
    const val FUNC_TEMP_MIN = 0x10060300        // HVAC_FUNC_TEMP_MIN
    const val FUNC_TEMP_STEP = 0x10060400       // HVAC_FUNC_TEMP_STEP
    const val FUNC_TEMP_DUAL = 0x10060500       // HVAC_FUNC_TEMP_DUAL（主副驾同步）
    const val FUNC_TEMP_UNIT = 0x10060600       // HVAC_FUNC_TEMP_UNIT
    const val FUNC_CIRCULATION = 0x10030100     // HVAC_FUNC_CIRCULATION
    const val FUNC_BLOWING_MODE = 0x10070100    // HVAC_FUNC_BLOWING_MODE
    const val FUNC_POWER = 0x10010100           // HVAC_FUNC_POWER
    const val FUNC_AUTO = 0x10010200            // HVAC_FUNC_AUTO（AUTO 总开关，AutoSwitchSignalClick）
    const val FUNC_AC = 0x10010300              // HVAC_FUNC_AC（A/C 压缩机）
    const val FUNC_AC_MAX = 0x10010400          // HVAC_FUNC_AC_MAX
    internal const val AC_MAX_KEY = "ac_max"
    internal const val POWER_VALIDATION_KEY = "hvac_power"  // 仅两分钟接口验证
    const val FUNC_DEFROST_FRONT = 0x10040100   // HVAC_FUNC_DEFROST_FRONT
    const val FUNC_DEFROST_FRONT_MAX = 0x10040200 // HVAC_FUNC_DEFROST_FRONT_MAX
    const val FUNC_DEFROST_REAR = 0x10040300    // HVAC_FUNC_DEFROST_REAR
    const val FUNC_ECO = 0x10080100             // HVAC_FUNC_ECO_SWITCH

    // ---- 座椅 ----
    const val FUNC_SEAT_VENT = 0x10050100       // HVAC_FUNC_SEAT_VENTILATION
    const val FUNC_SEAT_HEAT = 0x10050200       // HVAC_FUNC_SEAT_HEATING
    const val FUNC_SEAT_MASSAGE = 0x10050700    // HVAC_FUNC_SEAT_MASSAGE
    const val FUNC_SEAT_MASSAGE_SWITCH = 0x10050a00 // HVAC_FUNC_SEAT_MASSAGE_SWITCH
    const val FUNC_STEERING_WHEEL_HEAT = 0x10090100 // HVAC_FUNC_STEERING_WHEEL_HEAT

    val ALL: List<VehicleChannel> = listOf(
        VehicleChannel(
            "fan_manual", "主驾风量（手动）", FUNC_FAN_MANUAL, ZONE_DRIVER, 0, 9,
            "手动风量 1…9 档对应 0x10020101…09，关闭使用裸值 0"
        ),
        VehicleChannel(
            "fan_auto", "主驾风量（自动）", FUNC_FAN_AUTO, ZONE_DRIVER, 1, 5,
            "AUTO 风量 1…5 档对应复合值低字节 04、01、02、03、05"
        ),
        VehicleChannel(
            "temp_driver", "主驾空调温度", FUNC_TEMP, ZONE_TEMP_DRIVER, 15, 29,
            "默认 functionId=0x10060100，zone=1，目标温度范围为 15.5…28.5℃。" +
            "浮点写入由温度兼容性开关控制；整数目标编码为 round(℃ / 0.2)。" +
            "接口调用结果与真实温度观测分别处理"
        ),
        VehicleChannel(
            "temp_passenger", "副驾空调温度", FUNC_TEMP, ZONE_TEMP_PASSENGER, 15, 29,
            "与主驾共用功能号和编码，默认 zone=4；主副驾分别观测"
        ),
        VehicleChannel(
            "air_direction", "空调风向", FUNC_BLOWING_MODE, ZONE_DRIVER, 1, 7,
            "默认 functionId=0x10070100，取值 func+01…07，共 7 种风向模式"
        ),
        VehicleChannel(
            "recirc", "内外循环", FUNC_CIRCULATION, ZONE_RECIRC, 0, 1,
            "默认 functionId=0x10030100，固定使用全局区 0x80000000。" +
            "外循环为裸值 0，内循环为复合值 0x10030101；其余状态值视为未知"
        ),
        VehicleChannel(
            "auto_master", "AUTO 总开关", FUNC_AUTO, ZONE_GLOBAL, 0, 1,
            "AUTO 总开关使用 HVAC_FUNC_AUTO 0x10010200 和全局区 0x80000000。" +
            "配置值 0=关闭、1=开启；与手动风量的 AUTO 模式属于不同通道"
        ),
        VehicleChannel(
            "temp_dual", "双温同步（车机）", FUNC_TEMP_DUAL, ZONE_GLOBAL, 0, 1,
            "车机主副驾温度同步开关使用 HVAC_FUNC_TEMP_DUAL 0x10060500，" +
            "默认区域为全局区 0x80000000，配置值 0=关闭、1=开启"
        ),
        VehicleChannel(
            "ac", "A/C 压缩机开关", FUNC_AC, ZONE_GLOBAL, 0, 1,
            "A/C 开关使用 HVAC_FUNC_AC 0x10010300 和全局区 0x80000000，写入裸值 0/1。" +
            "接口返回值只记录调用结果，状态由有效事件或回读确认"
        ),
        VehicleChannel(
            "seat_vent", "主驾座椅通风", FUNC_SEAT_VENT, ZONE_SEAT_DRIVER, 0, 3,
            "默认 functionId=0x10050100，zone=1；关闭为裸值 0，1…3 档为复合值 func+1…3"
        ),
        VehicleChannel(
            "seat_heat", "主驾座椅加热", FUNC_SEAT_HEAT, ZONE_SEAT_DRIVER, 0, 3,
            "默认 functionId=0x10050200，zone=1；关闭为裸值 0，1…3 档为复合值 func+1…3"
        ),
        VehicleChannel(
            "seat_vent_passenger", "副驾座椅通风", FUNC_SEAT_VENT, ZONE_SEAT_PASSENGER, 0, 3,
            "默认 functionId=0x10050100，zone=4；关闭为裸值 0，1…3 档为复合值 func+1…3"
        ),
        VehicleChannel(
            "seat_heat_passenger", "副驾座椅加热", FUNC_SEAT_HEAT, ZONE_SEAT_PASSENGER, 0, 3,
            "默认 functionId=0x10050200，zone=4；关闭为裸值 0，1…3 档为复合值 func+1…3"
        ),
        VehicleChannel(
            "steering_heat", "方向盘加热", FUNC_STEERING_WHEEL_HEAT, 1, 0, 3,
            "默认 functionId=0x10090100，写入区域为主驾 zone=1，状态观测使用全局区，取值 func+0…3"
        )
    )

    fun byKey(key: String): VehicleChannel? = ALL.firstOrNull { it.key == key }

    /** 读取用户校准后的 functionId */
    fun funcOf(ctx: Context, key: String): Int {
        val def = byKey(key)?.defFunc ?: -1
        return Prefs.sp(ctx).getInt("ch_func_$key", def)
    }

    /** 读取用户配置的区域，内外循环固定使用全局区。 */
    fun zoneOf(ctx: Context, key: String): Int {
        if (key == "recirc") return ZONE_RECIRC
        val def = byKey(key)?.defZone ?: ZONE_DRIVER
        return Prefs.sp(ctx).getInt("ch_zone_$key", def)
    }

    /** 状态读取、事件匹配与诊断共用同一功能号，不依赖写入路由。 */
    internal fun observationFuncOf(ctx: Context, key: String): Int = when (key) {
        "defrost_front" -> FUNC_DEFROST_FRONT_MAX
        "defrost_rear" -> FUNC_DEFROST_REAR
        "steering_heat" -> FUNC_STEERING_WHEEL_HEAT
        AC_MAX_KEY -> FUNC_AC_MAX
        POWER_VALIDATION_KEY -> FUNC_POWER
        else -> funcOf(ctx, key)
    }

    /** 方向盘等状态按全局区观测；不改变方向盘写入的配置区域。 */
    internal fun observationZoneOf(ctx: Context, key: String): Int = when (key) {
        "defrost_front", "defrost_rear", "steering_heat", AC_MAX_KEY, POWER_VALIDATION_KEY -> ZONE_GLOBAL
        else -> zoneOf(ctx, key)
    }

    fun save(ctx: Context, key: String, func: Int, zone: Int) {
        Prefs.sp(ctx).edit()
            .putInt("ch_func_$key", func)
            .putInt("ch_zone_$key", zone)
            .apply()
    }

    /** 判断某功能是否已启用（functionId > 0） */
    fun enabled(ctx: Context, key: String): Boolean = funcOf(ctx, key) > 0
}
