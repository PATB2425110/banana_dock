package com.car.dockbar.ui

import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.car.dockbar.R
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
        val sliders = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        position.addView(sliders, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        showPositionSliders(sliders)
        position.addView(Button(this).apply {
            text = "重置位置"
            textSize = 14f
            minimumHeight = dp(48)
            setBackgroundResource(R.drawable.bg_settings_secondary_button)
            setTextColor(ContextCompat.getColorStateList(context, R.color.settings_action_text))
            setOnClickListener {
                Prefs.resetStatusBarTemperaturePosition(context)
                showPositionSliders(sliders)
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun showPositionSliders(sliders: LinearLayout) {
        // 初始值在绑定滑杆监听器前设置，自动坐标不会被写成自定义坐标。
        sliders.removeAllViews()
        addSeekRow(
            sliders, "左右位置（X）",
            Prefs.statusBarTemperatureXPx(this) ?: StatusBarTemperatureOverlay.defaultReferenceXPx(activity),
            Prefs.STATUS_BAR_TEMPERATURE_MAX_X_PX,
            format = { "$it px" },
            reloadDock = false,
            onChange = {},
            onProgress = { Prefs.setStatusBarTemperatureXPx(this, it) },
            separateValue = true,
        )
        addSeekRow(
            sliders, "上下位置（Y）",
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
