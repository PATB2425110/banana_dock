package com.car.dockbar.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

/**
 * Android 9 拟真苹果玻璃底色（无系统模糊）：
 * 双层半透明渐变 + 顶部镜面高光层 + 1.5px 顶部高光描边，矩形屏（cornerPx=0）下呈直角通栏。
 */
internal class AppleGlassDrawable(
    private val dark: Boolean,
    transparency: Int,
    private val cornerPx: Float
) : Drawable() {
    private val opacityScale = (100 - transparency.coerceIn(0, 100)) / 100f
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val rect = RectF()
    private val clipPath = Path()
    private var drawableAlpha = 255

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        updateShaders()
    }

    private fun scaledColor(baseAlpha: Int, rgb: Int): Int {
        val a = (baseAlpha * opacityScale * (drawableAlpha / 255f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (rgb and 0x00FFFFFF)
    }

    private fun updateShaders() {
        if (rect.isEmpty) {
            basePaint.shader = null
            sheenPaint.shader = null
            return
        }
        val topRgb = if (dark) 0x24262C else 0xF8F9FC
        val botRgb = if (dark) 0x14151A else 0xE8EBF2
        val topA = if (dark) 224 else 235
        val botA = if (dark) 236 else 230
        basePaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            scaledColor(topA, topRgb), scaledColor(botA, botRgb),
            Shader.TileMode.CLAMP
        )
        val sheenTopA = if (dark) 36 else 166
        val sheenEndY = rect.top + rect.height() * 0.30f
        sheenPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, sheenEndY,
            scaledColor(sheenTopA, 0xFFFFFF), Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        edgePaint.color = scaledColor(if (dark) 82 else 255, 0xFFFFFF)
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty || opacityScale <= 0f || drawableAlpha <= 0) return
        val radius = cornerPx.coerceIn(0f, rect.height() / 2f)
        val saved = canvas.save()
        if (radius > 0f) {
            clipPath.reset()
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
            canvas.clipPath(clipPath)
        }
        canvas.drawRect(rect, basePaint)
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.30f, sheenPaint)
        if (radius > 0f) {
            canvas.drawRoundRect(rect, radius, radius, edgePaint)
        } else {
            canvas.drawLine(rect.left, rect.top + 0.75f, rect.right, rect.top + 0.75f, edgePaint)
        }
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        updateShaders()
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
