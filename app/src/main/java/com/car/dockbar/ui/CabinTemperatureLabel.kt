package com.car.dockbar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.car.dockbar.util.Logx
import com.car.dockbar.util.Prefs
import com.car.dockbar.vehicle.VehicleController
import java.util.Locale

internal class CabinTemperatureLabel(
    private val ctx: Context,
    private val wm: WindowManager
) {
    private var label: ReadoutView? = null

    fun show(readout: String) {
        label?.let {
            it.setReadout(readout)
            return
        }
        val view = ReadoutView(ctx).apply { setReadout(readout) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.RIGHT
            x = TEXT_RIGHT_INSET_PX
            y = windowTopPx
            setTitle("Banana_Dock.CabinTemperature")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alpha = ctx.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: 0.8f
            }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess { label = view }
            .onFailure { Logx.e("车内温度：悬浮文字挂载失败", it) }
    }

    fun setTextColor(color: Int) {
        label?.setTextColor(color)
    }

    fun hide() {
        val view = label ?: return
        label = null
        runCatching { wm.removeViewImmediate(view) }
            .onFailure { Logx.e("车内温度：悬浮文字移除失败", it) }
    }

    private class ReadoutView(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.bold(ctx)
            textSize = TEXT_SIZE_PX
            color = DockIconView.fgColor
        }
        private val inkBounds = Rect()
        private var readout = ""

        fun setReadout(text: String) {
            if (readout == text) return
            readout = text
            contentDescription = text
            paint.getTextBounds(text, 0, text.length, inkBounds)
            requestLayout()
            invalidate()
        }

        fun setTextColor(color: Int) {
            if (paint.color == color) return
            paint.color = color
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(
                resolveSize(inkBounds.width() + 1, widthMeasureSpec),
                resolveSize(inkBounds.height() + 1, heightMeasureSpec)
            )
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawText(
                readout,
                width.toFloat() - inkBounds.right,
                TEXT_TOP_PX - windowTopPx - inkBounds.top,
                paint
            )
        }
    }

    companion object {
        private const val TEXT_RIGHT_INSET_PX = 115
        private const val TEXT_TOP_PX = 22f
        private const val TEXT_SIZE_PX = 25f
        private val windowTopPx = TEXT_TOP_PX.toInt()

        fun readout(ctx: Context): String {
            val cabin = if (Prefs.vehicleApiEnabled(ctx) && !Prefs.simulate(ctx)) {
                VehicleController.cabinTempC
            } else null
            val degrees = cabin?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "--"
            return "车内温度  $degrees°"
        }
    }
}
