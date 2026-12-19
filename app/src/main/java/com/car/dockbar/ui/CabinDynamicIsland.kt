package com.car.dockbar.ui

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.input.InputManager
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.car.dockbar.util.Logx
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 顶部状态栏「温度灵动岛」悬浮层（1920×1080 160DPI 坐标）：
 * - 无音乐：在时间右侧收窄为半透明黑底小温度胶囊
 * - 有音乐：专辑图以圆的内接正方形盖住原厂音符圆标；温度胶囊向左延伸为同色绿底，
 *   左端以与原厂右半圆严丝合缝的内凹半圆贴合，内部重绘时间并保持等距排列。
 */
internal class CabinDynamicIsland(
    private val ctx: Context,
    private val wm: WindowManager,
    private val onMusicClick: (() -> Unit)? = null
) {
    enum class Mode {
        IDLE,
        MUSIC,
        CALL,
        SOS
    }

    enum class Style {
        OSN20,
        OSN25
    }

    private var islandView: IslandView? = null
    private var touchView: View? = null
    private var mountedWm: WindowManager? = null
    private var mountedType: Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    private var mountedContext: Context = ctx

    fun show(
        tempReadout: String,
        mode: Mode,
        albumArt: Bitmap?,
        nightMode: Boolean,
        style: Style = Style.OSN20,
        songTitle: String = "",
        songArtist: String = "",
        collapseImmediately: Boolean = false
    ) {
        val a11y = ForegroundAppService.instance
        val targetType = if (a11y != null) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
        val targetWm = if (a11y != null) {
            a11y.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: wm
        } else {
            wm
        }
        if (islandView != null && mountedType != targetType) {
            hide()
        }
        val view = islandView ?: IslandView(a11y ?: ctx) { effectiveMode ->
            updateMusicTouchTarget(effectiveMode == Mode.MUSIC)
        }.also { created ->
            val params = WindowManager.LayoutParams(
                WINDOW_WIDTH_PX,
                WINDOW_HEIGHT_PX,
                targetType,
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
            val added = runCatching { targetWm.addView(created, params) }
                .onFailure { Logx.e("温度灵动岛：悬浮窗挂载失败(type=$targetType)", it) }
                .isSuccess
            if (!added) return
            islandView = created
            mountedWm = targetWm
            mountedType = targetType
            mountedContext = a11y ?: ctx
        }
        view.updateState(tempReadout, mode, albumArt, nightMode, style, songTitle, songArtist, collapseImmediately)
    }

    private fun updateMusicTouchTarget(active: Boolean) {
        if (onMusicClick == null || islandView == null) return
        val activeWm = mountedWm ?: return
        if (!active) {
            removeTouchTarget(activeWm)
            return
        }
        if (touchView != null) return
        val target = View(mountedContext).apply {
            setOnClickListener { onMusicClick.invoke() }
        }
        val params = WindowManager.LayoutParams(
            MUSIC_TOUCH_WIDTH_PX,
            PILL_HEIGHT_PX.toInt(),
            mountedType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = WINDOW_LEFT_PX.toInt()
            y = PILL_TOP_PX.toInt()
            setTitle("Banana_Dock.CabinIslandTouch")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
        }
        runCatching {
            activeWm.addView(target, params)
            touchView = target
        }.onFailure {
            Logx.e("温度灵动岛：音乐点击热区挂载失败(type=$mountedType)", it)
        }
    }

    private fun removeTouchTarget(activeWm: WindowManager) {
        val target = touchView ?: return
        touchView = null
        runCatching { activeWm.removeViewImmediate(target) }
            .onFailure { Logx.e("温度灵动岛：音乐点击热区移除失败", it) }
    }

    fun refreshClock() {
        islandView?.refreshClock()
    }

    fun hide() {
        val view = islandView ?: return
        val activeWm = mountedWm ?: wm
        removeTouchTarget(activeWm)
        islandView = null
        mountedWm = null
        view.release()
        runCatching { activeWm.removeViewImmediate(view) }
            .onFailure { Logx.e("温度灵动岛：悬浮窗移除失败", it) }
    }

    private class IslandView(
        ctx: Context,
        private val onModeChange: (Mode) -> Unit
    ) : View(ctx) {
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
        private val tempValuePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.regular(ctx)
            textSize = CLOCK_TEXT_SIZE_PX
            color = Color.WHITE
        }
        private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.regular(ctx)
            textSize = CLOCK_TEXT_SIZE_PX
            textScaleX = 1.02f
            color = Color.WHITE
        }
        private val fixedClockWidth = clockPaint.measureText("00:00")
        private val songPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = AppFont.regular(ctx)
            textSize = OSN25_SONG_TEXT_SIZE_PX
            color = Color.WHITE
        }
        private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val artMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }

        private val pillPath = Path()
        private val artClipPath = Path()
        private val artRect = RectF()
        private var lastMaskCx = -1f
        private var lastMaskCy = -1f
        private var lastMaskR = -1f
        private val textBounds = Rect()
        private val clockBounds = Rect()
        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        private var tempReadout = ""
        private var clockText = formatClockNow()
        private var currentMode = Mode.IDLE
        private var currentStyle = Style.OSN20
        private var lastExpandedStyle = Style.OSN20
        private var lastExpandedMode = Mode.IDLE
        private var lastExpandedColor = COLOR_GREEN_NIGHT
        private var playing = false
        private var nightMode = true
        private var albumArt: Bitmap? = null
        private var songTitle = ""
        private var songArtist = ""
        private var expandProgress = 0f
        private var targetProgress = 0f
        private var springVelocity = 0f
        private var springRunning = false
        private var lastFrameNanos = 0L
        private var holdPhase = 0
        private var holdTimerSec = 0f
        private var tailFactor = 0f
        private var collapseScheduled = false
        private var expandScheduled = false
        private var marqueeOffset = 0f
        private var marqueeMaxScroll = 0f
        private var marqueeDir = 1
        private var marqueePauseSec = MARQUEE_PAUSE_SEC
        private var marqueeRunning = false
        private val choreographer = Choreographer.getInstance()
        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!springRunning && !marqueeRunning) return
                val dt = if (lastFrameNanos == 0L) {
                    1f / 60f
                } else {
                    ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNanos = frameTimeNanos
                if (springRunning) stepSpring(dt)
                if (marqueeRunning && !springRunning && expandProgress >= 0.99f) stepMarquee(dt)
                invalidate()
                if (springRunning || marqueeRunning) {
                    choreographer.postFrameCallback(this)
                }
            }
        }
        private val expandRunnable = Runnable {
            expandScheduled = false
            if (!playing) {
                playing = true
                lastExpandedStyle = currentStyle
                lastExpandedMode = Mode.MUSIC
                lastExpandedColor = expandedColorFor(Mode.MUSIC, nightMode, currentStyle)
                setEffectiveMode(Mode.MUSIC)
                animateTo(1f)
            }
        }
        private val collapseRunnable = Runnable {
            collapseScheduled = false
            if (playing) {
                playing = false
                setEffectiveMode(Mode.IDLE)
                animateTo(0f)
            }
        }

        private fun setEffectiveMode(next: Mode) {
            if (currentMode != next) {
                currentMode = next
                onModeChange(next)
            }
            syncMarqueeState()
        }

        fun updateState(
            readout: String,
            mode: Mode,
            art: Bitmap?,
            isNight: Boolean,
            style: Style,
            title: String,
            artist: String,
            collapseImmediately: Boolean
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
            if (currentStyle != style) {
                currentStyle = style
                dirty = true
            }
            val nextArt = when {
                mode == Mode.MUSIC -> art
                mode == Mode.IDLE && playing -> albumArt
                else -> null
            }
            if (albumArt !== nextArt) {
                albumArt = nextArt
                dirty = true
            }
            val nextTitle = when {
                mode == Mode.MUSIC -> title
                mode == Mode.IDLE && playing -> songTitle
                else -> ""
            }
            val nextArtist = when {
                mode == Mode.MUSIC -> artist
                mode == Mode.IDLE && playing -> songArtist
                else -> ""
            }
            if (songTitle != nextTitle || songArtist != nextArtist) {
                songTitle = nextTitle
                songArtist = nextArtist
                marqueeOffset = 0f
                marqueeDir = 1
                marqueePauseSec = MARQUEE_PAUSE_SEC
                dirty = true
            }
            recomputeMarquee()
            syncMarqueeState()
            refreshClockInternal()
            val shouldExpand = mode != Mode.IDLE
            if (shouldExpand) {
                if (collapseScheduled) {
                    removeCallbacks(collapseRunnable)
                    collapseScheduled = false
                }
                if (!playing && mode == Mode.MUSIC) {
                    if (!expandScheduled) {
                        expandScheduled = true
                        postDelayed(expandRunnable, EXPAND_DELAY_MS)
                    }
                    if (dirty) invalidate()
                    return
                }
                if (expandScheduled) {
                    removeCallbacks(expandRunnable)
                    expandScheduled = false
                }
                lastExpandedStyle = style
                lastExpandedMode = mode
                val targetColor = expandedColorFor(mode, isNight, style)
                if (currentMode != mode || lastExpandedColor != targetColor) {
                    setEffectiveMode(mode)
                    lastExpandedColor = targetColor
                    dirty = true
                }
                if (!playing) {
                    playing = true
                    animateTo(1f)
                    return
                }
            } else {
                if (expandScheduled) {
                    removeCallbacks(expandRunnable)
                    expandScheduled = false
                }
                if (playing) {
                    if (currentMode == Mode.CALL || currentMode == Mode.SOS || collapseImmediately) {
                        if (collapseScheduled) {
                            removeCallbacks(collapseRunnable)
                            collapseScheduled = false
                        }
                        playing = false
                        setEffectiveMode(Mode.IDLE)
                        animateTo(0f)
                        return
                    }
                    if (!collapseScheduled) {
                        collapseScheduled = true
                        postDelayed(collapseRunnable, COLLAPSE_DELAY_MS)
                    }
                    if (dirty) invalidate()
                    return
                }
            }
            if (dirty) invalidate()
        }

        private fun expandedColorFor(mode: Mode, isNight: Boolean, style: Style): Int = when (mode) {
            Mode.CALL -> COLOR_PHONE_GREEN
            Mode.SOS -> COLOR_SOS_RED
            Mode.MUSIC, Mode.IDLE -> if (style == Style.OSN25) {
                COLOR_IDLE_BG
            } else if (isNight) {
                COLOR_GREEN_NIGHT
            } else {
                COLOR_GREEN_DAY
            }
        }

        fun refreshClock() {
            if (refreshClockInternal()) invalidate()
        }

        private fun formatClockNow(): String = timeFormat.format(Date())

        private fun refreshClockInternal(): Boolean {
            val now = formatClockNow()
            if (now == clockText) return false
            clockText = now
            clockPaint.getTextBounds(now, 0, now.length, clockBounds)
            return true
        }

        private fun recomputeMarquee() {
            val rawSong = buildSongText(songTitle, songArtist)
            if (rawSong.isEmpty()) {
                marqueeMaxScroll = 0f
                marqueeOffset = 0f
                return
            }
            val hasArt = albumArt != null && !albumArt!!.isRecycled
            val artRightLocal = if (hasArt) {
                OSN25_ART_LEFT_LOCAL + OSN25_ART_SIZE_PX
            } else {
                OSN25_ART_LEFT_LOCAL
            }
            val songAreaLeft = artRightLocal + OSN25_GAP_ART_TO_SONG_PX
            val songAreaRight = (CLOCK_CENTER_X_PX - WINDOW_LEFT_PX) - fixedClockWidth * 0.5f - OSN25_GAP_SONG_TO_CLOCK_PX
            val songAreaWidth = (songAreaRight - songAreaLeft).coerceAtLeast(0f)
            val rawWidth = songPaint.measureText(rawSong)
            marqueeMaxScroll = (rawWidth - songAreaWidth).coerceAtLeast(0f)
            marqueeOffset = marqueeOffset.coerceIn(0f, marqueeMaxScroll)
        }

        private fun syncMarqueeState() {
            val needMarquee = currentStyle == Style.OSN25 &&
                currentMode == Mode.MUSIC &&
                playing &&
                marqueeMaxScroll > 1f
            if (needMarquee) {
                if (!marqueeRunning) {
                    val wasStopped = !springRunning
                    marqueeRunning = true
                    if (wasStopped) {
                        lastFrameNanos = 0L
                        choreographer.postFrameCallback(frameCallback)
                    }
                }
            } else if (marqueeRunning) {
                marqueeRunning = false
                if (!springRunning) {
                    choreographer.removeFrameCallback(frameCallback)
                    lastFrameNanos = 0L
                }
            }
        }

        private fun stepMarquee(dt: Float) {
            if (marqueeMaxScroll <= 1f) return
            if (marqueePauseSec > 0f) {
                marqueePauseSec = (marqueePauseSec - dt).coerceAtLeast(0f)
                return
            }
            marqueeOffset += marqueeDir * MARQUEE_SPEED_PX_PER_SEC * dt
            if (marqueeOffset >= marqueeMaxScroll) {
                marqueeOffset = marqueeMaxScroll
                marqueeDir = -1
                marqueePauseSec = MARQUEE_PAUSE_SEC
            } else if (marqueeOffset <= 0f) {
                marqueeOffset = 0f
                marqueeDir = 1
                marqueePauseSec = MARQUEE_PAUSE_SEC
            }
        }

        private fun animateTo(target: Float) {
            if (target > 0.5f && targetProgress <= 0.5f) {
                holdPhase = 0
                holdTimerSec = 0f
                tailFactor = 0f
            }
            targetProgress = target
            val springSettled = abs(expandProgress - target) < 0.0004f && abs(springVelocity) < 0.001f
            val tailSettled = target <= 0.5f || holdPhase == 3
            if (springSettled && tailSettled) {
                expandProgress = target
                springVelocity = 0f
                stopSpring()
                invalidate()
                return
            }
            if (!springRunning) {
                val needPost = !marqueeRunning
                springRunning = true
                if (needPost) {
                    lastFrameNanos = 0L
                    choreographer.postFrameCallback(frameCallback)
                }
            }
        }

        private fun stepSpring(dt: Float) {
            val expanding = targetProgress > 0.5f
            val stiffness = if (expanding) SPRING_STIFFNESS_EXPAND else SPRING_STIFFNESS_COLLAPSE
            val dampingRatio = if (expanding) SPRING_DAMPING_EXPAND else SPRING_DAMPING_COLLAPSE
            val damping = 2f * dampingRatio * sqrt(stiffness)

            val h = dt / SPRING_SUBSTEPS
            for (i in 0 until SPRING_SUBSTEPS) {
                val force = -stiffness * (expandProgress - targetProgress) - damping * springVelocity
                springVelocity += force * h
                expandProgress += springVelocity * h
            }
            val springSettled = abs(expandProgress - targetProgress) < 0.0004f && abs(springVelocity) < 0.001f
            if (springSettled) {
                expandProgress = targetProgress
                springVelocity = 0f
            }

            if (expanding) {
                val tNow = expandProgress.coerceIn(0f, 1f)
                when (holdPhase) {
                    0 -> {
                        tailFactor = smoothstep(0f, 0.42f, tNow)
                        if (tNow >= 0.42f) {
                            holdPhase = 1
                            holdTimerSec = TAIL_HOLD_SEC
                            tailFactor = 1f
                        }
                    }
                    1 -> {
                        tailFactor = 1f
                        holdTimerSec -= dt
                        if (holdTimerSec <= 0f) {
                            holdPhase = 2
                            holdTimerSec = TAIL_RELEASE_SEC
                        }
                    }
                    2 -> {
                        holdTimerSec -= dt
                        val u = (holdTimerSec / TAIL_RELEASE_SEC).coerceIn(0f, 1f)
                        tailFactor = u * u * (3f - 2f * u)
                        if (holdTimerSec <= 0f) {
                            holdPhase = 3
                            tailFactor = 0f
                        }
                    }
                    else -> tailFactor = 0f
                }
            } else {
                holdPhase = 0
                holdTimerSec = 0f
                tailFactor = 0f
            }

            val tailSettled = !expanding || holdPhase == 3
            if (springSettled && tailSettled) {
                stopSpring()
            }
        }

        private fun stopSpring() {
            if (springRunning) {
                springRunning = false
                if (!marqueeRunning) {
                    choreographer.removeFrameCallback(frameCallback)
                    lastFrameNanos = 0L
                }
            }
        }

        fun release() {
            expandScheduled = false
            collapseScheduled = false
            marqueeRunning = false
            removeCallbacks(expandRunnable)
            removeCallbacks(collapseRunnable)
            stopSpring()
            choreographer.removeFrameCallback(frameCallback)
            lastFrameNanos = 0L
        }

        override fun onDraw(canvas: Canvas) {
            if (tempReadout.isEmpty()) return
            clockPaint.getTextBounds(clockText, 0, clockText.length, clockBounds)

            val baseTop = PILL_TOP_PX - WINDOW_TOP_PX
            val baseBottom = baseTop + PILL_HEIGHT_PX
            val pillCenterY = baseTop + PILL_HEIGHT_PX * 0.5f
            val clockBaseline = pillCenterY - (clockPaint.ascent() + clockPaint.descent()) * 0.5f + CLOCK_Y_OFFSET_PX
            val tempBaseline = pillCenterY - (textPaint.ascent() + textPaint.descent()) * 0.5f
            val songCenterBaseline = pillCenterY - (songPaint.ascent() + songPaint.descent()) * 0.5f

            val clockCenterLocal = CLOCK_CENTER_X_PX - WINDOW_LEFT_PX
            val clockWidth = clockPaint.measureText(clockText)
            val clockLeftLocal = clockCenterLocal - clockWidth * 0.5f
            val fixedClockHalfW = fixedClockWidth * 0.5f
            val tempStartLocal = clockCenterLocal + fixedClockHalfW + GAP_CLOCK_TO_TEMP_PX
            val splitIdx = tempReadout.lastIndexOf(' ')
            val hasSplitValue = splitIdx in 1 until (tempReadout.length - 1)
            val tempPrefix = if (hasSplitValue) tempReadout.substring(0, splitIdx + 1) else tempReadout
            val tempValue = if (hasSplitValue) tempReadout.substring(splitIdx + 1) else ""
            val tempPrefixWidth = textPaint.measureText(tempPrefix)
            val tempWidth = if (hasSplitValue) {
                tempPrefixWidth + tempValuePaint.measureText(tempValue)
            } else {
                tempPrefixWidth
            }

            val idleLeftLocal = tempStartLocal - PILL_END_PADDING_PX
            val stockArcLeftLocal = STOCK_RIGHT_ARC_LEFT_PX - WINDOW_LEFT_PX
            val baseRightLocal = tempStartLocal + tempWidth + PILL_END_PADDING_PX

            val t = expandProgress.coerceIn(0f, 1f)
            val overshoot = expandProgress - 1f
            val isExpanding = targetProgress > 0.5f
            val midArc = sin(Math.PI * t).toFloat()
            val plateau = if (isExpanding) tailFactor else 0f

            // 展开：上下柔和收窄（~4.5px）并顺滑拉长椭圆尾部，克制过冲；
            // 回收：左右同时向内压缩，被压缩的体积往上下挤压鼓起（~5.5px）后顺滑归位
            val waistDelta = if (isExpanding) {
                midArc * 4.5f - maxOf(0f, overshoot) * 6f
            } else {
                -midArc * 5.5f + maxOf(0f, -expandProgress) * 8f
            }
            val pillTop = baseTop + waistDelta
            val pillBottom = baseBottom - waistDelta
            val pillMidY = (pillTop + pillBottom) * 0.5f
            val ry = ((pillBottom - pillTop) * 0.5f).coerceAtLeast(1f)
            val rxRight = if (isExpanding) {
                ry * (1f + plateau * 0.45f + maxOf(0f, overshoot) * 1.4f)
            } else {
                (ry * (1f - midArc * 0.18f)).coerceAtLeast(4f)
            }
            val rxLeft = if (isExpanding) {
                ry * (1f + midArc * 0.30f)
            } else {
                (ry * (1f - midArc * 0.16f)).coerceAtLeast(4f)
            }

            val stretchRight = if (isExpanding) {
                plateau * 30f + maxOf(0f, overshoot) * 120f
            } else {
                -midArc * 18f + (if (expandProgress < 0f) expandProgress * 120f else 0f)
            }
            val shrinkLeft = if (isExpanding) {
                0f
            } else {
                midArc * 20f + maxOf(0f, -expandProgress) * 60f
            }

            val activeStyle = if (currentMode == Mode.IDLE) lastExpandedStyle else currentStyle
            val activeExpandMode = if (currentMode == Mode.IDLE) lastExpandedMode else currentMode
            val isOsn25Music = activeStyle == Style.OSN25 && activeExpandMode == Mode.MUSIC

            val rawTopBottomLeftX: Float
            val rawMidLeftX: Float
            if (isOsn25Music) {
                rawMidLeftX = lerp(idleLeftLocal, OSN25_LEFT_LOCAL, t) + shrinkLeft
                rawTopBottomLeftX = rawMidLeftX + rxLeft
            } else {
                rawTopBottomLeftX = lerp(idleLeftLocal + rxLeft, stockArcLeftLocal, t) + shrinkLeft
                rawMidLeftX = lerp(idleLeftLocal, stockArcLeftLocal + rxLeft, t) + shrinkLeft
            }
            val rightEdgeLocal = (baseRightLocal + stretchRight).coerceAtLeast(rawTopBottomLeftX + rxRight + 2f)
            val topBottomLeftX = rawTopBottomLeftX.coerceAtMost(rightEdgeLocal - rxRight - 2f)
            val midLeftX = rawMidLeftX.coerceAtMost(rightEdgeLocal - rxRight)

            // 1. Draw fluid morphing pill with elliptical caps & volume-conserving squeeze
            pillPath.reset()
            pillPath.moveTo(topBottomLeftX, pillTop)
            pillPath.lineTo(rightEdgeLocal - rxRight, pillTop)
            pillPath.arcTo(
                rightEdgeLocal - 2f * rxRight,
                pillTop,
                rightEdgeLocal,
                pillBottom,
                -90f,
                180f,
                false
            )
            pillPath.lineTo(topBottomLeftX, pillBottom)
            val ctrlX = lerp(topBottomLeftX, midLeftX, BEZIER_CIRCLE_KAPPA)
            val ctrlYOffset = ry * BEZIER_CIRCLE_KAPPA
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

            val activeColor = if (currentMode == Mode.IDLE) {
                lastExpandedColor
            } else {
                expandedColorFor(currentMode, nightMode, currentStyle)
            }
            fillPaint.color = if (t >= 0.999f) {
                activeColor
            } else {
                argbEvaluator.evaluate(t, COLOR_IDLE_BG, activeColor) as Int
            }
            canvas.drawPath(pillPath, fillPaint)

            val borderAlpha = if (isOsn25Music) {
                0x24
            } else if (t < 0.99f) {
                ((1f - t) * 0x24).toInt().coerceIn(0, 0x24)
            } else {
                0
            }
            if (borderAlpha > 0) {
                strokePaint.color = (borderAlpha shl 24) or 0x00FFFFFF
                canvas.drawPath(pillPath, strokePaint)
            }

            // 2. Staggered clock reveal (appears after pill opens past 28%, with scale & slide)
            val contentT = ((expandProgress - 0.28f) / 0.72f).coerceIn(0f, 1.08f)
            if (contentT > 0.01f) {
                val clockAlpha = (contentT * 1.15f * 255f).toInt().coerceIn(0, 255)
                val clockScale = lerp(0.84f, 1f, contentT.coerceIn(0f, 1.04f))
                val clockShiftX = (1f - contentT.coerceIn(0f, 1f)) * 12f
                val clockPivotX = clockLeftLocal + clockWidth * 0.5f + clockShiftX
                val clockPivotY = baseTop + PILL_HEIGHT_PX * 0.5f

                clockPaint.alpha = clockAlpha
                canvas.save()
                canvas.scale(clockScale, clockScale, clockPivotX, clockPivotY)
                canvas.drawText(clockText, clockLeftLocal + clockShiftX, clockBaseline, clockPaint)
                canvas.restore()
            }

            // 3. Draw cabin temperature with subtle spring inertia following the right edge
            val tempInertiaX = if (isExpanding) {
                midArc * 8f + maxOf(0f, overshoot) * 40f
            } else {
                midArc * 2f + (if (expandProgress < 0f) expandProgress * 25f else 0f)
            }
            val tempX = tempStartLocal + tempInertiaX
            canvas.drawText(tempPrefix, tempX, tempBaseline, textPaint)
            if (hasSplitValue) {
                val tempValueBaseline = pillCenterY - (tempValuePaint.ascent() + tempValuePaint.descent()) * 0.5f - 1f
                canvas.drawText(tempValue, tempX + tempPrefixWidth, tempValueBaseline, tempValuePaint)
            }

            // 4. Staggered album art: OSN2.5 uses uncropped square inside left cap; OSN2.0 uses feathered circle
            val art = albumArt
            if ((currentMode == Mode.MUSIC || currentMode == Mode.IDLE) && contentT > 0.01f && art != null && !art.isRecycled) {
                val artAlpha = (contentT * 1.2f * 255f).toInt().coerceIn(0, 255)
                val cy = baseTop + PILL_HEIGHT_PX * 0.5f
                if (isOsn25Music) {
                    val cx = OSN25_ART_LEFT_LOCAL + OSN25_ART_SIZE_PX * 0.5f
                    val scale = lerp(0.62f, 1f, contentT)
                    val half = (OSN25_ART_SIZE_PX * 0.5f) * scale
                    val cornerRadius = OSN25_ART_CORNER_RADIUS_PX * scale
                    artRect.set(cx - half, cy - half, cx + half, cy + half)
                    artClipPath.reset()
                    artClipPath.addRoundRect(artRect, cornerRadius, cornerRadius, Path.Direction.CW)
                    artPaint.alpha = artAlpha
                    canvas.save()
                    canvas.clipPath(artClipPath)
                    canvas.drawBitmap(art, null, artRect, artPaint)
                    canvas.restore()
                } else {
                    val cx = NOTE_CENTER_X_PX - WINDOW_LEFT_PX
                    val artRadius = (NOTE_CIRCLE_DIAMETER_PX / 2f) * lerp(0.62f, 1f, contentT)
                    artRect.set(cx - artRadius, cy - artRadius, cx + artRadius, cy + artRadius)

                    if (lastMaskCx != cx || lastMaskCy != cy || lastMaskR != artRadius) {
                        lastMaskCx = cx
                        lastMaskCy = cy
                        lastMaskR = artRadius
                        val solidStop = ((artRadius - NOTE_EDGE_FADE_PX) / artRadius).coerceIn(0f, 0.99f)
                        artMaskPaint.shader = RadialGradient(
                            cx,
                            cy,
                            artRadius.coerceAtLeast(1f),
                            intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                            floatArrayOf(0f, solidStop, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }

                    artPaint.alpha = artAlpha
                    val saveCount = canvas.saveLayer(artRect, null)
                    canvas.drawBitmap(art, null, artRect, artPaint)
                    canvas.drawRect(artRect, artMaskPaint)
                    canvas.restoreToCount(saveCount)
                }
            }

            // 5. OSN2.5 single-line song title & artist between square art and clock (centered; ping-pong marquee when long)
            if (isOsn25Music && contentT > 0.01f) {
                val rawSong = buildSongText(songTitle, songArtist)
                if (rawSong.isNotEmpty()) {
                    val hasArt = art != null && !art.isRecycled
                    val artRightLocal = if (hasArt) {
                        OSN25_ART_LEFT_LOCAL + OSN25_ART_SIZE_PX
                    } else {
                        OSN25_ART_LEFT_LOCAL
                    }
                    val songAreaLeft = artRightLocal + OSN25_GAP_ART_TO_SONG_PX
                    val fixedClockLeftLocal = clockCenterLocal - fixedClockHalfW
                    val songAreaRight = fixedClockLeftLocal - OSN25_GAP_SONG_TO_CLOCK_PX
                    val songAreaWidth = (songAreaRight - songAreaLeft).coerceAtLeast(0f)
                    if (songAreaWidth > 8f) {
                        val rawWidth = songPaint.measureText(rawSong)
                        val songAlpha = (contentT * 1.15f * 255f).toInt().coerceIn(0, 255)
                        val songShiftX = (1f - contentT.coerceIn(0f, 1f)) * 12f
                        val songBaseline = songCenterBaseline
                        val drawX = if (rawWidth > songAreaWidth) {
                            songAreaLeft - marqueeOffset.coerceIn(0f, (rawWidth - songAreaWidth).coerceAtLeast(0f)) + songShiftX
                        } else {
                            ((artRightLocal + fixedClockLeftLocal - rawWidth) * 0.5f)
                                .coerceIn(songAreaLeft, songAreaRight - rawWidth) + songShiftX
                        }
                        songPaint.alpha = songAlpha
                        canvas.save()
                        canvas.clipRect(songAreaLeft, pillTop, songAreaRight, pillBottom)
                        canvas.drawText(rawSong, drawX, songBaseline, songPaint)
                        canvas.restore()
                    }
                }
            }
        }

        private fun buildSongText(title: String, artist: String): String = when {
            title.isNotEmpty() && artist.isNotEmpty() -> "$title - $artist"
            title.isNotEmpty() -> title
            else -> artist
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
            val u = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return u * u * (3f - 2f * u)
        }
    }

    companion object {
        private const val WINDOW_LEFT_PX = 612f
        private const val WINDOW_TOP_PX = 2f
        private const val WINDOW_WIDTH_PX = 780
        private const val WINDOW_HEIGHT_PX = 68
        private const val MUSIC_TOUCH_WIDTH_PX = 308
        private const val PILL_TOP_PX = 14f
        private const val PILL_HEIGHT_PX = 44f
        private const val PILL_RADIUS_PX = 22f
        private const val TEXT_TOP_PX = 22f

        private const val STOCK_RIGHT_ARC_LEFT_PX = 877f
        // 固定时间位置与大小：不随左右元素（音乐/车内温度）改动而变化
        private const val CLOCK_CENTER_X_PX = 960f
        private const val CLOCK_TEXT_SIZE_PX = 31f
        private const val CLOCK_Y_OFFSET_PX = -1f

        private const val GAP_CLOCK_TO_TEMP_PX = 25f
        private const val PILL_END_PADDING_PX = 18f
        private const val TEXT_SIZE_PX = 24f

        private const val NOTE_CENTER_X_PX = 656f
        private const val NOTE_CIRCLE_DIAMETER_PX = 40f
        private const val NOTE_EDGE_FADE_PX = 4f
        private const val OSN25_LEFT_LOCAL = 0f
        private const val OSN25_ART_LEFT_LOCAL = 16f
        private const val OSN25_ART_SIZE_PX = 32f
        private const val OSN25_ART_CORNER_RADIUS_PX = 6f
        private const val OSN25_GAP_ART_TO_SONG_PX = 14f
        private const val OSN25_GAP_SONG_TO_CLOCK_PX = 20f
        private const val OSN25_SONG_TEXT_SIZE_PX = 24f
        private const val MARQUEE_SPEED_PX_PER_SEC = 36f
        private const val MARQUEE_PAUSE_SEC = 1.2f

        private const val COLOR_IDLE_BG = 0xB3000000.toInt()
        private const val COLOR_GREEN_NIGHT = 0xFF339586.toInt()
        private const val COLOR_GREEN_DAY = 0xFF48B5A5.toInt()
        private const val COLOR_PHONE_GREEN = 0xFF34C759.toInt()
        private const val COLOR_SOS_RED = 0xFFED372D.toInt()
        private const val SPRING_STIFFNESS_EXPAND = 85f
        private const val SPRING_DAMPING_EXPAND = 0.85f
        private const val SPRING_STIFFNESS_COLLAPSE = 105f
        private const val SPRING_DAMPING_COLLAPSE = 0.85f
        private const val SPRING_SUBSTEPS = 4
        private const val TAIL_HOLD_SEC = 0.10f
        private const val TAIL_RELEASE_SEC = 0.50f
        private const val EXPAND_DELAY_MS = 500L
        private const val COLLAPSE_DELAY_MS = 2500L
        private const val BEZIER_CIRCLE_KAPPA = 0.55228475f
    }
}
