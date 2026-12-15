package com.car.dockbar.ui

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.car.dockbar.util.Logx
import com.car.dockbar.util.Prefs
import com.car.dockbar.vehicle.VehicleController
import java.util.Locale

/** 在原厂状态栏居中时钟右侧显示最近观测到的车内、车外温度。 */
internal class StatusBarTemperatureOverlay(private val service: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var attached = false
    private var windowManager: WindowManager? = null
    private var label: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    private val vehicleListener: (VehicleController.State) -> Unit = { refresh() }
    private val expiryCheck = Runnable { refresh() }

    fun start() {
        if (started) return
        started = true
        VehicleController.addListener(vehicleListener)
    }

    fun updatePosition() {
        if (!started || !attached) return
        val view = label ?: return
        val layout = params ?: return
        view.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        setPosition(view, layout)
        runCatching { windowManager?.updateViewLayout(view, layout) }
            .onFailure { Logx.e("更新状态栏温度位置失败", it); hide() }
    }

    fun stop() {
        if (started) {
            started = false
            VehicleController.removeListener(vehicleListener)
        }
        main.removeCallbacks(expiryCheck)
        hide()
        windowManager = null
    }

    private fun refresh() {
        if (!started) return
        runCatching { render() }
            .onFailure { Logx.e("刷新状态栏温度失败", it); hide() }
    }

    private fun render() {
        val now = SystemClock.elapsedRealtime()
        if (!Prefs.vehicleApiEnabled(service) || Prefs.simulate(service) || !VehicleController.state.connected) {
            hide()
            return
        }
        val temperatures = VehicleController.sensorTemperatureSnapshot(now)
        val cabin = temperatures.cabinC
        val ambient = temperatures.ambientC
        if (cabin == null && ambient == null) {
            hide()
            return
        }

        val cabinText = cabin?.let { String.format(Locale.US, "%.1f℃", it) } ?: "--℃"
        val ambientText = ambient?.let { String.format(Locale.US, "%.1f℃", it) } ?: "--℃"
        val text = "内 $cabinText  外 $ambientText"
        val view = label ?: createLabel().also { label = it }
        if (view.text != text) {
            view.text = text
            view.contentDescription = "车内温度 $cabinText，车外温度 $ambientText"
        }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val layout = params ?: createParams().also { params = it }
        setPosition(view, layout)
        val wm = windowManager ?: (service.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .also { windowManager = it }
        if (attached) {
            wm.updateViewLayout(view, layout)
        } else {
            wm.addView(view, layout)
            attached = true
        }
        scheduleExpiry(temperatures.nextExpiryAtMs, now)
    }

    private fun createLabel() = TextView(service).apply {
        textSize = 16f
        setTextColor(Color.WHITE)
        setShadowLayer(dp(2).toFloat(), 0f, 0f, Color.BLACK)
        gravity = Gravity.CENTER
        includeFontPadding = false
        isSingleLine = true
    }

    private fun createParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        packageName = service.packageName
    }

    private fun setPosition(view: TextView, layout: WindowManager.LayoutParams) {
        val clockWidth = Paint().apply { textSize = CLOCK_TEXT_SIZE_PX }.measureText("23:59").toInt()
        layout.x = view.measuredWidth / 2 + clockWidth / 2 + dp(20)
        layout.y = ((statusBarHeightPx() - view.measuredHeight) / 2).coerceAtLeast(0)
    }

    private fun statusBarHeightPx(): Int {
        val resources = service.resources
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id != 0) resources.getDimensionPixelSize(id) else dp(48)
    }

    private fun scheduleExpiry(expiryAtMs: Long?, now: Long) {
        main.removeCallbacks(expiryCheck)
        if (expiryAtMs != null) {
            main.postDelayed(expiryCheck, (expiryAtMs - now + 1L).coerceAtLeast(1L))
        }
    }

    private fun hide() {
        main.removeCallbacks(expiryCheck)
        val view = label
        label = null
        params = null
        if (attached && view != null) {
            runCatching { windowManager?.removeViewImmediate(view) }
                .onFailure { Logx.e("移除状态栏温度失败", it) }
        }
        attached = false
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val CLOCK_TEXT_SIZE_PX = 32f
    }
}
