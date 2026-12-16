package com.car.dockbar.ui

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.car.dockbar.R
import com.car.dockbar.dock.DockIconTheme
import com.car.dockbar.util.Logx
import com.car.dockbar.util.Prefs
import com.car.dockbar.vehicle.VehicleController
import java.util.Locale
import kotlin.math.ceil

/** 在原厂状态栏居中时钟右侧显示车外、车内温度。 */
internal class StatusBarTemperatureOverlay(private val service: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = CLOCK_TEXT_SIZE_PX
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private var started = false
    private var attached = false
    private var windowManager: WindowManager? = null
    private var label: TemperatureStatusView? = null
    private var params: WindowManager.LayoutParams? = null

    private val vehicleListener: (VehicleController.State) -> Unit = { refresh() }
    private val iconThemeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.DOCK_ICON_THEME_KEY) {
            label?.setIconTheme(Prefs.dockIconTheme(service))
        }
    }
    private val expiryCheck = Runnable { refresh() }

    fun start() {
        if (started) return
        started = true
        Prefs.sp(service).registerOnSharedPreferenceChangeListener(iconThemeListener)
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
            Prefs.sp(service).unregisterOnSharedPreferenceChangeListener(iconThemeListener)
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
        val view = label ?: TemperatureStatusView(service).also { label = it }
        view.setTemperatures(ambientText, cabinText)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(statusBarHeightPx(), View.MeasureSpec.EXACTLY)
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

    private fun createParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        statusBarHeightPx(),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        packageName = service.packageName
    }

    private fun setPosition(view: TemperatureStatusView, layout: WindowManager.LayoutParams) {
        val clockWidth = clockPaint.measureText("23:59").toInt()
        layout.x = view.measuredWidth / 2 + clockWidth / 2 + dp(20) + TEMPERATURE_OFFSET_X_PX
        layout.y = 0
        layout.height = statusBarHeightPx()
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

    private inner class TemperatureStatusView(context: Context) : View(context) {
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.WHITE
            textSize = 28f * resources.displayMetrics.scaledDensity
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.BLACK)
        }
        private val outdoorIconPaint = Paint(textPaint).apply { color = 0xFFFFD166.toInt() }
        private val cabinIconPaint = Paint(textPaint).apply { color = 0xFF9DDCFF.toInt() }
        private val textMetrics = Paint.FontMetrics()
        private val clockMetrics = Paint.FontMetrics()
        private val iconSize = dp(22).toFloat()
        private var iconTheme = Prefs.dockIconTheme(context)
        private var outdoorIcon = loadIcon(R.drawable.ic_solid_status_temperature_outdoor)
        private var cabinIcon = loadIcon(R.drawable.ic_solid_status_temperature_cabin)
        private val iconGap = dp(7).toFloat()
        private val groupGap = dp(18).toFloat()
        private val sidePadding = dp(3).toFloat()
        private var ambientText = "--℃"
        private var cabinText = "--℃"

        fun setIconTheme(theme: DockIconTheme) {
            if (iconTheme == theme) return
            iconTheme = theme
            outdoorIcon = loadIcon(R.drawable.ic_solid_status_temperature_outdoor)
            cabinIcon = loadIcon(R.drawable.ic_solid_status_temperature_cabin)
            invalidate()
        }

        fun setTemperatures(ambient: String, cabin: String) {
            if (ambientText == ambient && cabinText == cabin) return
            ambientText = ambient
            cabinText = cabin
            contentDescription = "车外温度 $ambient，车内温度 $cabin"
            requestLayout()
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desiredWidth = ceil(
                iconSize * 2 + iconGap * 2 + groupGap + sidePadding * 2 +
                    textPaint.measureText(ambientText) + textPaint.measureText(cabinText)
            ).toInt()
            setMeasuredDimension(
                resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(statusBarHeightPx(), heightMeasureSpec)
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            clockPaint.getFontMetrics(clockMetrics)
            textPaint.getFontMetrics(textMetrics)
            // 以时钟基线为锚点，按实车截图校准温度与图标的垂直位置。
            val baseline = height / 2f - (clockMetrics.ascent + clockMetrics.descent) / 2f +
                TEMPERATURE_OFFSET_Y_PX
            val iconCenterY = baseline + (textMetrics.ascent + textMetrics.descent) / 2f
            var x = sidePadding
            drawIcon(canvas, outdoorIcon, x + iconSize / 2f, iconCenterY, outdoorIconPaint)
            x += iconSize + iconGap
            canvas.drawText(ambientText, x, baseline, textPaint)
            x += textPaint.measureText(ambientText) + groupGap
            drawIcon(canvas, cabinIcon, x + iconSize / 2f, iconCenterY, cabinIconPaint)
            x += iconSize + iconGap
            canvas.drawText(cabinText, x, baseline, textPaint)
        }

        private fun loadIcon(resourceId: Int): Bitmap {
            val drawable = requireNotNull(context.getDrawable(iconTheme.drawable(resourceId)))
            // 透明度遮罩让 Android 9 的 Canvas 用图标颜色绘制字形，同时保留黑色阴影。
            return Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ALPHA_8).apply {
                density = Bitmap.DENSITY_NONE
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(this))
            }
        }

        private fun drawIcon(canvas: Canvas, icon: Bitmap, centerX: Float, centerY: Float, paint: Paint) {
            canvas.drawBitmap(icon, centerX - icon.width / 2f, centerY - icon.height / 2f, paint)
        }
    }
    private companion object {
        const val CLOCK_TEXT_SIZE_PX = 32f
        // 实车原始截图的像素偏移不随屏幕密度缩放。
        const val TEMPERATURE_OFFSET_X_PX = 24
        const val TEMPERATURE_OFFSET_Y_PX = -3f
    }
}
