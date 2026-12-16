package com.car.dockbar.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import com.car.dockbar.util.Logx
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 顶部状态栏「温度灵动岛」悬浮层（1920×1080 160DPI 坐标）：
 * - 无音乐：在时间右侧收窄为半透明黑底小温度胶囊
 * - 有音乐：专辑图以圆的内接正方形盖住原厂音符圆标；温度胶囊向左延伸为同色绿底，
 *   左端以与原厂右半圆严丝合缝的内凹半圆贴合，内部重绘时间并保持等距排列。
 */
internal class CabinDynamicIsland(
    private val ctx: Context,
    private val wm: WindowManager
) {
    private var islandView: IslandView? = null

    fun show(
        tempReadout: String,
        isPlaying: Boolean,
        albumArt: Bitmap?,
        nightMode: Boolean
    ) {
        val view = islandView ?: IslandView(ctx).also { created ->
            val params = WindowManager.LayoutParams(
                WINDOW_WIDTH_PX,
                WINDOW_HEIGHT_PX,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                x = WINDOW_LEFT_PX.toInt()
                y = WINDOW_TOP_PX.toInt()
                setTitle("Banana_Dock.CabinIsland")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            }
            val added = runCatching { wm.addView(created, params) }
                .onFailure { Logx.e("温度灵动岛：悬浮窗挂载失败", it) }
                .isSuccess
            if (!added) return
            islandView = created
        }
        view.updateState(tempReadout, isPlaying, albumArt, nightMode)
    }

    fun refreshClock() {
        islandView?.refreshClock()
    }

    fun hide() {
        val view = islandView ?: return
        islandView = null
        view.release()
        runCatching { wm.removeViewImmediate(view) }
            .onFailure { Logx.e("温度灵动岛：悬浮窗移除失败", it) }
    }

    private class IslandView(ctx: Context) : View(ctx) {
        private val argbEvaluator = ArgbEvaluator()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.regular(ctx)
            textSize = TEXT_SIZE_PX
            color = Color.WHITE
        }
        private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.regular(ctx)
            textSize = TEXT_SIZE_PX
            color = Color.WHITE
        }
        private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private val pillPath = Path()
        private val artClipPath = Path()
        private val artRect = RectF()
        private val textBounds = Rect()
        private val clockBounds = Rect()
        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        private var tempReadout = ""
        private var clockText = timeFormat.format(Date())
        private var playing = false
        private var nightMode = true
        private var albumArt: Bitmap? = null
        private var expandProgress = 0f
        private var animator: ValueAnimator? = null

        fun updateState(
            readout: String,
            isPlaying: Boolean,
            art: Bitmap?,
            isNight: Boolean
        ) {
            var dirty = false
            if (tempReadout != readout) {
                tempReadout = readout
                textPaint.getTextBounds(readout, 0, readout.length, textBounds)
                dirty = true
            }
            if (nightMode != isNight) {
                nightMode = isNight
                dirty = true
            }
            if (albumArt !== art) {
                albumArt = art
                dirty = true
            }
            refreshClockInternal()
            if (playing != isPlaying) {
                playing = isPlaying
                animateTo(if (isPlaying) 1f else 0f)
                return
            }
            if (dirty) invalidate()
        }

        fun refreshClock() {
            if (refreshClockInternal()) invalidate()
        }

        private fun refreshClockInternal(): Boolean {
            val now = timeFormat.format(Date())
            if (now == clockText) return false
            clockText = now
            clockPaint.getTextBounds(now, 0, now.length, clockBounds)
            return true
        }

        private fun animateTo(target: Float) {
            animator?.cancel()
            val start = expandProgress
            if (start == target) {
                invalidate()
                return
            }
            animator = ValueAnimator.ofFloat(start, target).apply {
                duration = ANIM_DURATION_MS
                interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                addUpdateListener { va ->
                    expandProgress = va.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun release() {
            animator?.cancel()
            animator = null
        }

        override fun onDraw(canvas: Canvas) {
            if (tempReadout.isEmpty()) return
            clockPaint.getTextBounds(clockText, 0, clockText.length, clockBounds)

            val h = PILL_HEIGHT_PX
            val r = PILL_RADIUS_PX
            val sharedBaseline = TEXT_TOP_PX - WINDOW_TOP_PX - textBounds.top
            val textCenterLocal = (TEXT_TOP_PX - WINDOW_TOP_PX) + textBounds.height() / 2f
            val pillTop = textCenterLocal - h / 2f
            val pillBottom = pillTop + h
            val pillMidY = pillTop + r

            val clockLeftLocal = CLOCK_LEFT_PX - WINDOW_LEFT_PX
            val clockWidth = clockPaint.measureText(clockText)
            val tempStartLocal = clockLeftLocal + clockWidth + GAP_CLOCK_TO_TEMP_PX
            val tempWidth = textPaint.measureText(tempReadout)

            val idleLeftLocal = tempStartLocal - PILL_END_PADDING_PX
            val stockArcLeftLocal = STOCK_RIGHT_ARC_LEFT_PX - WINDOW_LEFT_PX
            val rightEdgeLocal = tempStartLocal + tempWidth + PILL_END_PADDING_PX

            val t = expandProgress.coerceIn(0f, 1f)
            val topBottomLeftX = lerp(idleLeftLocal + r, stockArcLeftLocal, t)
            val midLeftX = lerp(idleLeftLocal, stockArcLeftLocal + r, t)

            // 1. Draw morphing pill centered vertically on the text's position
            pillPath.reset()
            pillPath.moveTo(topBottomLeftX, pillTop)
            pillPath.lineTo(rightEdgeLocal - r, pillTop)
            pillPath.arcTo(
                rightEdgeLocal - 2f * r,
                pillTop,
                rightEdgeLocal,
                pillBottom,
                -90f,
                180f,
                false
            )
            pillPath.lineTo(topBottomLeftX, pillBottom)
            val ctrlX = lerp(topBottomLeftX, midLeftX, BEZIER_CIRCLE_KAPPA)
            val ctrlYOffset = r * BEZIER_CIRCLE_KAPPA
            pillPath.cubicTo(
                ctrlX,
                pillBottom,
                midLeftX,
                pillMidY + ctrlYOffset,
                midLeftX,
                pillMidY
            )
            pillPath.cubicTo(
                midLeftX,
                pillMidY - ctrlYOffset,
                ctrlX,
                pillTop,
                topBottomLeftX,
                pillTop
            )
            pillPath.close()

            val greenColor = if (nightMode) COLOR_GREEN_NIGHT else COLOR_GREEN_DAY
            fillPaint.color = if (t >= 0.999f) {
                greenColor
            } else {
                argbEvaluator.evaluate(t, COLOR_IDLE_BG, greenColor) as Int
            }
            canvas.drawPath(pillPath, fillPaint)

            if (t < 0.99f) {
                val borderAlpha = ((1f - t) * 0x24).toInt().coerceIn(0, 0x24)
                strokePaint.color = (borderAlpha shl 24) or 0x00FFFFFF
                canvas.drawPath(pillPath, strokePaint)
            }

            // 2. Draw clock inside extended green area once extension reaches clock
            // Share the exact same baseline as cabin temperature so digits and Chinese text align cleanly
            if (t > 0.05f) {
                clockPaint.alpha = ((t - 0.05f) / 0.95f * 255f).toInt().coerceIn(0, 255)
                canvas.drawText(clockText, clockLeftLocal, sharedBaseline, clockPaint)
            }

            // 3. Draw cabin temperature (22px from screen top)
            canvas.drawText(tempReadout, tempStartLocal, sharedBaseline, textPaint)

            // 4. Draw album art (inscribed square centered vertically on the capsule/text centerline)
            val art = albumArt
            if (t > 0.05f && art != null && !art.isRecycled) {
                val artAlpha = ((t - 0.05f) / 0.95f * 255f).toInt().coerceIn(0, 255)
                val cx = NOTE_CENTER_X_PX - WINDOW_LEFT_PX
                val cy = pillMidY

                // Inscribed square strictly inside the circle's inner diameter (preserve stock white circle)
                val halfSide = (NOTE_SQUARE_SIDE_PX / 2f) * lerp(0.75f, 1f, t)
                artRect.set(cx - halfSide, cy - halfSide, cx + halfSide, cy + halfSide)
                artClipPath.reset()
                artClipPath.addRoundRect(artRect, 3f, 3f, Path.Direction.CW)
                artPaint.alpha = artAlpha
                canvas.save()
                canvas.clipPath(artClipPath)
                canvas.drawBitmap(art, null, artRect, artPaint)
                canvas.restore()
            }
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    }

    companion object {
        private const val WINDOW_LEFT_PX = 632f
        private const val WINDOW_TOP_PX = 10f
        private const val WINDOW_WIDTH_PX = 688
        private const val WINDOW_HEIGHT_PX = 52
        private const val PILL_HEIGHT_PX = 42f
        private const val PILL_RADIUS_PX = 21f
        private const val TEXT_TOP_PX = 22f

        private const val STOCK_RIGHT_ARC_LEFT_PX = 881f
        private const val CLOCK_LEFT_PX = 926f
        private const val GAP_CLOCK_TO_TEMP_PX = 25f
        private const val PILL_END_PADDING_PX = 18f
        private const val TEXT_SIZE_PX = 29f

        private const val NOTE_CENTER_X_PX = 654f
        private const val NOTE_CIRCLE_RADIUS_PX = 17f
        private const val NOTE_SQUARE_SIDE_PX = 22f

        private const val COLOR_IDLE_BG = 0x8F000000.toInt()
        private const val COLOR_GREEN_NIGHT = 0xFF339586.toInt()
        private const val COLOR_GREEN_DAY = 0xFF48B5A5.toInt()
        private const val ANIM_DURATION_MS = 420L
        private const val BEZIER_CIRCLE_KAPPA = 0.55228475f
    }
}
