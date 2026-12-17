package com.car.dockbar.ui

import android.widget.LinearLayout
import com.car.dockbar.util.Prefs

internal class StatusBarTemperatureSettingsPage(activity: MainActivity, root: LinearLayout) :
    SettingsPage(activity, MainActivity.SECTION_STATUS_BAR_TEMPERATURE, root) {

    override fun buildLayout() {
        val position = object : SettingsPageLayout(activity) {
            fun build(): LinearLayout {
                heading(root, "状态栏温度", "调整车内外温度在屏幕上的显示位置")
                return card(
                    root, "显示位置",
                    "以 1920 × 1080 屏幕的左上角为原点。温度标签到达屏幕边缘时贴边显示。",
                )
            }
        }.build()
        addSeekRow(
            position, "左右位置（X）",
            Prefs.statusBarTemperatureXPx(this) ?: StatusBarTemperatureOverlay.defaultReferenceXPx(activity),
            Prefs.STATUS_BAR_TEMPERATURE_MAX_X_PX,
            format = { "$it px" },
            reloadDock = false,
            onChange = {},
            onProgress = { Prefs.setStatusBarTemperatureXPx(this, it) },
            separateValue = true,
        )
        addSeekRow(
            position, "上下位置（Y）",
            Prefs.statusBarTemperatureYPx(this),
            Prefs.STATUS_BAR_TEMPERATURE_MAX_Y_PX,
            format = { "$it px" },
            reloadDock = false,
            onChange = {},
            onProgress = { Prefs.setStatusBarTemperatureYPx(this, it) },
            separateValue = true,
        )
    }
}
