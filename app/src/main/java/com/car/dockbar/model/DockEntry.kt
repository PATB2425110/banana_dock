package com.car.dockbar.model

import android.content.Context
import com.car.dockbar.util.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dock 上的一个条目�?
 *
 * 对齐吉利 oneOS Dock（com.geely.dockbar）的设计�?
 * - 内置控件（温�?风�?风向/通风/循环/座椅/音乐/设置）用 kind="builtin"
 * - 用户自己添加的第三方 App �?kind="app"（保留原图标，不加色�?
 * 全部条目序列化成 JSON 存在 SharedPreferences，增删改都即时生效�?
 */
data class DockEntry(
    val id: String,
    /** "builtin" = 内置控件�?app" = 用户添加的应�?*/
    val kind: String,
    /** kind=builtin 时为 [Builtin.action]；kind=app 时为包名（兼容旧字段�?*/
    val action: String,
    val label: String,
    /** kind=app �?Activity 全名，可为空（空则用 LAUNCHER intent 启动�?*/
    val cls: String = "",
    /** 占几个等分槽位（音乐卡片默认 3�?*/
    val span: Int = 1
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("action", action)
        put("label", label)
        put("cls", cls)
        put("span", span)
    }

    companion object {
        fun fromJson(o: JSONObject): DockEntry = DockEntry(
            id = o.optString("id"),
            kind = o.optString("kind", "builtin"),
            action = o.optString("action"),
            label = o.optString("label"),
            cls = o.optString("cls", ""),
            span = o.optInt("span", 1).coerceIn(1, 6)
        )
    }
}

/**
 * 内置控件清单。每�?action 对应一�?View，由 [com.car.dockbar.ui.DockEntryViewFactory] 生成�?
 *
 * 顺序即默�?Dock 的默认排布，与原硬编码版本完全一致（音乐卡片�?3 槽）�?
 */
// ┌──────────────────────────────────────────────────────────────────�?
// �?�?可见元素编号总览（纯注释，不影响任何运行逻辑）★                    �?
// �? D01–D22 = Dock 栏上的可见控件（见下�?Builtin 枚举各项前的[Dnn]�?  �?
// �? S01–Snn = 设置主界面的可见条目（见 MainActivity 中各 addSwitchRow/   �?
// �?            addSeekRow/smallBtn 前的[Snn] 注释�?                   �?
// �? P01–Pnn = 弹窗内的可见条目（温�?座椅/风向/AQI/应用面板…）           �?
// └──────────────────────────────────────────────────────────────────�?
enum class Builtin(
    val action: String,
    val label: String,
    val span: Int,
    val separatorBefore: Boolean,
    val hint: String = "",
    /** true = 不在「添加内置控件」列表里出现（已被组合控件取代的旧条目） */
    val hidden: Boolean = false
) {
    HOME("home", "返回桌面", 1, false, "单击返回桌面 · 双击打开最近任务（后台应用列表）"),
    MUSIC("music", "音乐信息", 3, true, "封面 + 歌名 + 播放键，宽度自适应 295~500px"),
    LYRIC("lyric", "歌词悬浮窗", 1, true, "单击开/关歌词悬浮窗，长按打开歌词设置"),
    VOLUME("volume", "音量", 1, false, "单击打开音量面板：媒体、导航"),
    SETTINGS("settings", "车机设置", 1, true, "单击打开车机设置，长按打开 Dock 设置页"),
    APP_DRAWER(
        "app_drawer", "快捷应用", 1, false,
        "打开快捷应用面板（2×3 应用格）；长按 → 进设置选择这 6 个应用；面板内长按图标可拖动换位"
    ),
    TEMP_DRIVER_COMBO("temp_driver_combo", "主驾温度(旧)", 3, false, "组合按钮：− 主驾温度 +，点中间开空调面板", hidden = true),
    TEMP_PASSENGER_COMBO("temp_passenger_combo", "副驾温度(旧)", 3, true, "组合按钮：− 副驾温度 +，长按中间切双温同步", hidden = true),
    FAN_COMBO("fan_combo", "风速", 3, false, "组合按钮：− 风速 +，点中间开空调面板"),
    TEMP_DOWN_DRIVER("temp_down_driver", "主驾温度-", 1, false, "主驾降温 1 档"),
    TEMP_DRIVER("temp_driver", "主驾温度", 1, false, "显示主驾温度，单击开空调面板，长按切 AC"),
    TEMP_UP_DRIVER("temp_up_driver", "主驾温度+", 1, false, "主驾升温 1 档"),
    AIR("air", "空调风向", 1, true, "单击循环切换风向，长按打开面板"),
    VENT("vent", "主驾座椅通风", 1, false, "单击降档，长按升档"),
    SEAT_HEAT("seat_heat", "主驾座椅加热", 1, false, "单击降档，长按升档"),
    FAN_DOWN("fan_down", "风速-", 1, false, "手动风速 -1 档", hidden = true),
    FAN("fan", "风速", 1, false, "显示/调节风速档位", hidden = true),
    FAN_UP("fan_up", "风速+", 1, false, "手动风速 +1 档", hidden = true),
    RECIRC("recirc", "内外循环", 1, true, "切换内/外循环"),
    SEAT("seat", "座椅设置", 1, true, "打开座椅/空调面板"),
    TEMP_DOWN_PASSENGER("temp_down_passenger", "副驾温度-", 1, true, "副驾降温 1 档"),
    TEMP_PASSENGER("temp_passenger", "副驾温度", 1, false, "显示副驾温度，单击开空调面板，长按切双温同步"),
    TEMP_UP_PASSENGER("temp_up_passenger", "副驾温度+", 1, false, "副驾升温 1 档"),
    DEFROST_FRONT(
        "defrost_front", "前挡加热", 1, false,
        "前挡除雾/加热开关（0x10040100）；单击切换，开启时图标点亮。默认不在 Dock，需在设置里手动添加"
    ),
    DEFROST_REAR(
        "defrost_rear", "后挡除霜", 1, false,
        "后挡除雾/加热开关（0x10040300）；单击切换，开启时图标点亮。默认不在 Dock，需在设置里手动添加"
    ),
    STEERING_HEAT(
        "steering_heat", "方向盘加热", 1, false,
        "方向盘加热档位（0x10090100，zone=1 主驾）；单击降档、长按升档，图标按档位切换。默认不在 Dock，需在设置里手动添加"
    ),
    FAN_ICON(
        "fan_icon", "风速图标", 2, false,
        "独立风速图标（无左右调节按钮，宽为风速组合的 2/3）；关闭时单击开 1 档，开启时单击关闭，长按切换 AUTO"
    ),
    FAN_ICON_OUTLINE(
        "fan_icon_outline", "风速图标（细线）", 2, false,
        "独立风速细线空心图标（功能与显示同「风速图标」，保留 5 档温控渐变配色）；关闭时单击开 1 档，开启时单击关闭，长按切换 AUTO"
    );

    companion object {
        fun of(action: String): Builtin? = values().firstOrNull { it.action == action }
    }
}

/**
 * Dock 条目持久化（JSON 数组�?SharedPreferences）�?
 */
object DockEntries {

    private fun defaults(): List<DockEntry> = listOf(
        DockEntry("b_home", "builtin", Builtin.HOME.action, Builtin.HOME.label, span = 1),
        DockEntry("b_music", "builtin", Builtin.MUSIC.action, Builtin.MUSIC.label, span = 3),
        DockEntry("b_settings", "builtin", Builtin.SETTINGS.action, Builtin.SETTINGS.label),
        DockEntry("b_app_drawer", "builtin", Builtin.APP_DRAWER.action, Builtin.APP_DRAWER.label),
        DockEntry("b_temp_down_driver", "builtin", Builtin.TEMP_DOWN_DRIVER.action, Builtin.TEMP_DOWN_DRIVER.label, span = Builtin.TEMP_DOWN_DRIVER.span),
        DockEntry("b_temp_driver", "builtin", Builtin.TEMP_DRIVER.action, Builtin.TEMP_DRIVER.label, span = Builtin.TEMP_DRIVER.span),
        DockEntry("b_temp_up_driver", "builtin", Builtin.TEMP_UP_DRIVER.action, Builtin.TEMP_UP_DRIVER.label, span = Builtin.TEMP_UP_DRIVER.span),
        DockEntry("b_air", "builtin", Builtin.AIR.action, Builtin.AIR.label),
        DockEntry("b_fan_combo", "builtin", Builtin.FAN_COMBO.action, Builtin.FAN_COMBO.label, span = Builtin.FAN_COMBO.span),
        DockEntry("b_recirc", "builtin", Builtin.RECIRC.action, Builtin.RECIRC.label),
        DockEntry("b_seat", "builtin", Builtin.SEAT.action, Builtin.SEAT.label),
        DockEntry("b_temp_down_passenger", "builtin", Builtin.TEMP_DOWN_PASSENGER.action, Builtin.TEMP_DOWN_PASSENGER.label, span = Builtin.TEMP_DOWN_PASSENGER.span),
        DockEntry("b_temp_passenger", "builtin", Builtin.TEMP_PASSENGER.action, Builtin.TEMP_PASSENGER.label, span = Builtin.TEMP_PASSENGER.span),
        DockEntry("b_temp_up_passenger", "builtin", Builtin.TEMP_UP_PASSENGER.action, Builtin.TEMP_UP_PASSENGER.label, span = Builtin.TEMP_UP_PASSENGER.span)
    )

    fun defaultsMutable(): MutableList<DockEntry> = defaults().toMutableList()

    fun load(ctx: Context): MutableList<DockEntry> {
        val raw = Prefs.entriesJson(ctx)
        if (raw.isBlank()) return defaultsMutable()
        val loaded = runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<DockEntry>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out.add(DockEntry.fromJson(it)) }
            }
            out
        }.getOrNull() ?: return defaultsMutable()
        // v1.4.20 起「快捷应用」从车机设置按钮里独立成一个按钮（紧挨其后）�?
        // 老配置里没有这一条，升级时补插到车机设置后面，避免升级后入口消失�?
        val migrateMissingEntries = !Prefs.sp(ctx).getBoolean("dock_entries_explicit_layout", false) && loaded.isNotEmpty()
        if (migrateMissingEntries && loaded.none { it.kind == "builtin" && it.action == Builtin.APP_DRAWER.action }) {
            val entry = DockEntry(
                "b_app_drawer", "builtin",
                Builtin.APP_DRAWER.action, Builtin.APP_DRAWER.label
            )
            val at = loaded.indexOfFirst {
                it.kind == "builtin" && it.action == Builtin.SETTINGS.action
            }
            if (at >= 0) loaded.add(at + 1, entry) else loaded.add(entry)
            save(ctx, loaded)
        }
        if (migrateMissingEntries && loaded.none { it.kind == "builtin" && it.action == Builtin.VOLUME.action }) {
            val entry = DockEntry(
                "b_volume", "builtin",
                Builtin.VOLUME.action, Builtin.VOLUME.label
            )
            val at = loaded.indexOfFirst {
                it.kind == "builtin" && it.action == Builtin.LYRIC.action
            }
            if (at >= 0) loaded.add(at + 1, entry) else loaded.add(entry)
            save(ctx, loaded)
        }
        // v1.4.24 起「主驾温�?/ 副驾温度 / 风速」的「− �?+」三件套融合成单个组合按钮�?
        // 老配置里是三条独立条目：把值条目原位替换成组合条目，并删掉两侧�?± 条目�?
        var comboChanged = false
        comboChanged = migrateCombo(loaded, Builtin.FAN.action, Builtin.FAN_DOWN.action, Builtin.FAN_UP.action, Builtin.FAN_COMBO) || comboChanged
        if (!Prefs.sp(ctx).getBoolean("dock_entries_temp_split3_v1", false)) {
            comboChanged = splitTempToThree(
                loaded,
                Builtin.TEMP_DRIVER_COMBO.action,
                "temp_ctrl_driver",
                Builtin.TEMP_DOWN_DRIVER,
                Builtin.TEMP_DRIVER,
                Builtin.TEMP_UP_DRIVER
            ) || comboChanged
            comboChanged = splitTempToThree(
                loaded,
                Builtin.TEMP_PASSENGER_COMBO.action,
                "temp_ctrl_passenger",
                Builtin.TEMP_DOWN_PASSENGER,
                Builtin.TEMP_PASSENGER,
                Builtin.TEMP_UP_PASSENGER
            ) || comboChanged
            Prefs.sp(ctx).edit().putBoolean("dock_entries_temp_split3_v1", true).apply()
        }
        if (comboChanged) save(ctx, loaded)
        Prefs.sp(ctx).edit().putBoolean("dock_entries_explicit_layout", true).apply()

        // v3.13.8：音乐卡宽度已与 span 解耦（弹�?295~500px），
        // 3.13.7 曾把 span 迁到 5，这里无伤害地残�?5 也不影响布局，不再迁移�?
        return loaded
    }

    /** 三件�?�?组合条目：值条目原位替换为 combo，�?条目删除；只�?± 没有值时�?± 处落位。返回是否发生了变更 */
    /** 将旧的温度组合按钮（或 2 键版调节按钮）拆分为「− / 温度 / +」三个 1 槽独立按钮。返回是否发生了变更 */
    private fun splitTempToThree(
        list: MutableList<DockEntry>,
        comboAction: String,
        ctrlAction: String,
        down: Builtin,
        value: Builtin,
        up: Builtin
    ): Boolean {
        val comboIdx = list.indexOfFirst { it.kind == "builtin" && it.action == comboAction }
        if (comboIdx >= 0) {
            list.removeAt(comboIdx)
            var insertAt = comboIdx
            listOf(down, value, up).forEach { b ->
                if (list.none { it.kind == "builtin" && it.action == b.action }) {
                    list.add(insertAt++, DockEntry("b_${b.action}", "builtin", b.action, b.label, span = b.span))
                }
            }
            return true
        }
        val ctrlIdx = list.indexOfFirst { it.kind == "builtin" && it.action == ctrlAction }
        if (ctrlIdx < 0) return false
        list.removeAt(ctrlIdx)
        val valIdx = list.indexOfFirst { it.kind == "builtin" && it.action == value.action }
        if (valIdx >= 0) {
            if (list.none { it.kind == "builtin" && it.action == down.action }) {
                list.add(valIdx, DockEntry("b_${down.action}", "builtin", down.action, down.label, span = down.span))
            }
            val newValIdx = list.indexOfFirst { it.kind == "builtin" && it.action == value.action }
            if (list.none { it.kind == "builtin" && it.action == up.action }) {
                list.add(newValIdx + 1, DockEntry("b_${up.action}", "builtin", up.action, up.label, span = up.span))
            }
        } else {
            var insertAt = ctrlIdx
            listOf(down, up).forEach { b ->
                if (list.none { it.kind == "builtin" && it.action == b.action }) {
                    list.add(insertAt++, DockEntry("b_${b.action}", "builtin", b.action, b.label, span = b.span))
                }
            }
        }
        return true
    }

    private fun migrateCombo(
        list: MutableList<DockEntry>,
        valueAction: String,
        minusAction: String,
        plusAction: String,
        combo: Builtin
    ): Boolean {
        val hasCombo = list.any { it.kind == "builtin" && it.action == combo.action }
        val valueIdx = list.indexOfFirst { it.kind == "builtin" && it.action == valueAction }
        val minusIdx = list.indexOfFirst { it.kind == "builtin" && it.action == minusAction }
        val plusIdx = list.indexOfFirst { it.kind == "builtin" && it.action == plusAction }
        if (hasCombo) {
            // 已有组合条目：只清理残留的旧 ± 条目
            val removed = list.removeAll {
                it.kind == "builtin" && (it.action == minusAction || it.action == plusAction)
            }
            // v1.4.24 首版迁移出的 combo �?1 槽，统一升到 combo.span�? 槽，与原三件套等宽）
            val idx = list.indexOfFirst { it.kind == "builtin" && it.action == combo.action }
            var spanFixed = false
            if (idx >= 0 && list[idx].span < combo.span) {
                list[idx] = list[idx].copy(span = combo.span)
                spanFixed = true
            }
            return removed || spanFixed
        }
        val at = if (valueIdx >= 0) valueIdx else maxOf(minusIdx, plusIdx)
        if (at < 0) return false // 三件套都没有，无需迁移
        val old = list[at]
        list[at] = DockEntry(
            "b_${combo.action}", "builtin",
            combo.action, combo.label,
            // 组合按钮�?3 槽（与原三件套等宽）；用户若手动加宽过值条目则尊重更大�?
            span = maxOf(old.span, combo.span)
        )
        list.removeAll {
            it.kind == "builtin" && (it.action == minusAction || it.action == plusAction)
        }
        return true
    }

    fun save(ctx: Context, list: List<DockEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        Prefs.setEntriesJson(ctx, arr.toString())
        Prefs.sp(ctx).edit().putBoolean("dock_entries_explicit_layout", true).apply()
    }

    fun reset(ctx: Context) = save(ctx, defaults())

    /** 追加一个内置控件（已存在则忽略，避免重复堆叠） */
    fun addBuiltin(ctx: Context, b: Builtin): List<DockEntry> {
        val list = load(ctx)
        if (list.none { it.kind == "builtin" && it.action == b.action }) {
            list.add(DockEntry("b_${b.action}", "builtin", b.action, b.label, span = b.span))
            save(ctx, list)
        }
        return list
    }

    /** 追加一个自定义 App；同包名可重复添加（比如放两个音乐入口） */
    fun addApp(ctx: Context, label: String, pkg: String, cls: String): List<DockEntry> {
        val list = load(ctx)
        list.add(
            DockEntry(
                id = "app_${System.currentTimeMillis()}_${pkg.hashCode()}",
                // kind=app 时包名存�?action 字段里（见类注释），本类没有 pkg 参数
                kind = "app", action = pkg, label = label, cls = cls, span = 1
            )
        )
        save(ctx, list)
        return list
    }

    fun remove(ctx: Context, id: String): List<DockEntry> {
        val list = load(ctx).filter { it.id != id }.toMutableList()
        save(ctx, list)
        return list
    }

    fun move(ctx: Context, from: Int, to: Int): List<DockEntry> {
        val list = load(ctx)
        if (from !in list.indices || to !in list.indices) return list
        val e = list.removeAt(from)
        list.add(to, e)
        save(ctx, list)
        return list
    }
}
