package com.car.dockbar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.car.dockbar.R
import kotlin.math.roundToInt

/**
 * Dock 栏根容器。
 *
 * HOME 优先保留锁定尺寸；音乐卡在 295~500px 区间内伸缩，
 * 其余条目按基础宽度等比分配余量。[Lp.span] 仅作为元数据保留。
 *
 * 同时它自己绘制：
 *  - 圆角半透明底色（透明度 / 颜色 / 圆角都可在配置页实时调）
 *  - 音乐卡两侧的竖分隔线（画在卡片边缘，不占布局宽度）
 */
class DockLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    /**
     * @param fixedWidthPx 用于按比例分配的基础宽度。
     * @param flexMinPx 音乐卡宽度下限。
     * @param flexMaxPx 音乐卡宽度上限。
     * @param lockedWidthPx 大于 0 时优先保留该宽度。
     * @param lockedHeightPx 大于 0 时限制高度，否则占满 Dock。
     */
    class Lp(
        var span: Int,
        var separatorBefore: Boolean,
        var fixedWidthPx: Int = 0,
        var flexMinPx: Int = 0,
        var flexMaxPx: Int = 0,
        lockedWidthPx: Int = 0,
        lockedHeightPx: Int = 0
    ) : ViewGroup.LayoutParams(lockedWidthPx, lockedHeightPx)

    /**
     * ★ v3.13.0：磨砂玻璃样式**已整体移除**。
     *
     * 用户要求：「取消这个模糊玻璃，改成纯白/纯黑，浓度调节变成透明度调节」。
     * 玻璃底色 / 磨砂纹理 / sheen 高光 / 内阴影 / 顶部高光弧全部删除，
     * 底色只剩两种形态：
     *  - 纯色（[bgColor]）：白天纯白、夜间纯黑，不透明度由「底色透明度」滑杆控制
     *  - 渐变（[bgColors]）：整条高度连续爬升，**顶部最透 → 底部最浓**
     */
    var bgColor: Int = 0x59000000
        set(v) { field = v; invalidate() }

    /**
     * 渐变底色（>= 2 个 ARGB，按顺序插值）。
     * null = 不用渐变，退回纯色 [bgColor]。
     *
     * ★ v3.13.0：色标由 util/GradientSpec 生成 —— **整条高度连续爬升**，
     *   顶部最透 → 底部最浓（不再有 v3.12.0 的底部 30% 平段）。
     */
    var bgColors: IntArray? = null
        set(v) { field = v; rebuildShader() }

    /** 渐变方向：0=上→下 1=下→上 2=左→右 3=右→左 */
    var gradientAngle: Int = 0
        set(v) { field = v; rebuildShader() }

    /** 圆角半径 px */
    var cornerRadius: Float = 0f
        set(v) { field = v; invalidate() }

    var separatorColor: Int = 0x33FFFFFF
        set(v) { field = v; invalidate() }

    /** 分隔线上下留白占高度的比例 */
    var separatorInsetRatio: Float = 0.28f

    var showSeparators: Boolean = true
        set(v) { field = v; invalidate() }

    /** 手指按下 / 松开 Dock。true = 正在操作，自动隐藏倒计时要停。 */
    var onPressChanged: ((Boolean) -> Unit)? = null

    /** 融合态下整片 [HOME..MUSIC] 区域的统一点击回调（立即返回系统桌面） */
    var onFusedClick: (() -> Unit)? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f }
    private val fusedPressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x38FFFFFF }
    private val rect = RectF()
    private val fusedRect = RectF()

    private var fusedHomeView: View? = null
    private var fusedMusicView: DockMusicView? = null
    private var musicHomeFused: Boolean = false
    private var fusedPressed: Boolean = false
    private var fusedActivePointerId: Int = MotionEvent.INVALID_POINTER_ID

    /** 当前生效的渐变着色器，null 表示纯色模式 */
    private var bgShader: Shader? = null

    /**
     * ★ v3.13.16：**毛玻璃底图**（PixelCopy 抓屏 + 降采样模糊的结果）。
     * null = 不画毛玻璃层（其它三种形态）。
     * 用 BitmapShader + drawRoundRect 绘制，自带圆角裁剪。
     */
    var blurBitmap: android.graphics.Bitmap? = null
        set(v) { field = v; blurShader = v?.let { android.graphics.BitmapShader(it, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) }; invalidate() }

    private var blurShader: android.graphics.Shader? = null
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        alpha = 210
    }

    private var lefts = IntArray(0)
    private var rights = IntArray(0)

    init {
        setWillNotDraw(false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onPressChanged?.invoke(true)
                if (musicHomeFused && isInFusedRegion(ev.x, ev.y)) {
                    fusedActivePointerId = ev.getPointerId(0)
                    fusedPressed = true
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (fusedActivePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = ev.findPointerIndex(fusedActivePointerId)
                    if (idx < 0 || !isInFusedRegion(ev.getX(idx), ev.getY(idx))) {
                        if (fusedPressed) {
                            fusedPressed = false
                            invalidate()
                        }
                    } else if (!fusedPressed) {
                        fusedPressed = true
                        invalidate()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val upIdx = ev.actionIndex
                if (ev.getPointerId(upIdx) == fusedActivePointerId) {
                    val shouldClick = fusedPressed && isInFusedRegion(ev.getX(upIdx), ev.getY(upIdx))
                    clearFusedTouch()
                    if (shouldClick) onFusedClick?.invoke()
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                onPressChanged?.invoke(false)
                if (fusedActivePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = ev.findPointerIndex(fusedActivePointerId)
                    val shouldClick = fusedPressed && idx >= 0 && isInFusedRegion(ev.getX(idx), ev.getY(idx))
                    clearFusedTouch()
                    if (shouldClick) onFusedClick?.invoke()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                onPressChanged?.invoke(false)
                if (fusedActivePointerId != MotionEvent.INVALID_POINTER_ID || fusedPressed) {
                    clearFusedTouch()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun clearFusedTouch() {
        fusedActivePointerId = MotionEvent.INVALID_POINTER_ID
        if (fusedPressed) {
            fusedPressed = false
            invalidate()
        }
    }

    private fun isInFusedRegion(x: Float, y: Float): Boolean {
        val home = fusedHomeView ?: return false
        val music = fusedMusicView ?: return false
        return MusicHomeFusionPolicy.isPointInFusedRegion(x, y, home.left, music.right, height)
    }

    /** 切换 HOME + 音乐卡融合态：隐藏音乐卡左侧分割线，并让两块共享整片按压态 */
    fun setMusicHomeFusion(homeView: View?, musicView: DockMusicView?, active: Boolean) {
        val canFuse = active && homeView != null && musicView != null &&
            indexOfChild(homeView) >= 0 && indexOfChild(musicView) == indexOfChild(homeView) + 1
        if (!MusicHomeFusionPolicy.stateChanged(
                currentFused = musicHomeFused,
                currentHome = fusedHomeView,
                currentMusic = fusedMusicView,
                nextFused = canFuse,
                candidateHome = homeView,
                candidateMusic = musicView
            )
        ) return

        fusedHomeView?.setBackgroundResource(R.drawable.bg_item_press)
        fusedMusicView?.setBackgroundResource(R.drawable.bg_item_press)

        musicHomeFused = canFuse
        clearFusedTouch()
        if (canFuse) {
            fusedHomeView = homeView
            fusedMusicView = musicView
            homeView?.background = null
            musicView?.background = null
        } else {
            fusedHomeView = null
            fusedMusicView = null
        }
        invalidate()
    }

    fun addItem(entry: BuiltEntry) {
        addView(entry.view, Lp(
            entry.span, entry.separator, entry.fixedWidthPx, entry.flexMinPx, entry.flexMaxPx,
            entry.lockedWidthPx, entry.lockedHeightPx
        ))
    }

    /** 尺寸变化后渐变要重新构造（LinearGradient 绑定的是固定坐标） */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader()
    }

    /** 根据 [bgColors] + [gradientAngle] + 当前尺寸重建着色器 */
    private fun rebuildShader() {
        val colors = bgColors
        if (colors == null || colors.size < 2 || width <= 0 || height <= 0) {
            bgShader = null
            bgPaint.shader = null
            invalidate()
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()

        // ★ v3.13.0：渐变改为**整条高度连续爬升**（顶部最透 → 底部最浓）。
        //   v3.12.0 是「顶部 70% 平段 + 底部 30% 爬升」，
        //   用户反馈「而不是只变底部的浓度」→ 现在上下整条都在变。
        //   具体的 alpha 曲线见 util/GradientSpec.kt（设置页预览复用同一份实现）。
        val vertical = gradientAngle == 0 || gradientAngle == 1
        val expColors: IntArray
        val positions: FloatArray?
        if (vertical) {
            // 上→下：起点(最透)在顶部，终点(最浓)在底部
            val ramp = if (gradientAngle == 0) {
                com.car.dockbar.util.GradientSpec.verticalRampColors(colors)
            } else {
                // 下→上：把色标反过来
                com.car.dockbar.util.GradientSpec.verticalRampColors(colors.reversedArray())
            }
            expColors = ramp
            positions = com.car.dockbar.util.GradientSpec.rampPositions(ramp.size)
        } else {
            // 左右方向：等距插值即可
            expColors = colors
            positions = null
        }

        val shader = when (gradientAngle) {
            1 -> LinearGradient(
                0f, h, 0f, 0f, expColors, positions,
                Shader.TileMode.CLAMP
            )
            2 -> LinearGradient(
                0f, 0f, w, 0f, expColors, positions,
                Shader.TileMode.CLAMP
            )
            3 -> LinearGradient(
                w, 0f, 0f, 0f, expColors, positions,
                Shader.TileMode.CLAMP
            )
            else -> LinearGradient(
                0f, 0f, 0f, h, expColors, positions,
                Shader.TileMode.CLAMP
            )
        }
        bgShader = shader
        bgPaint.shader = shader
        invalidate()
    }

    /**
     * 反色切换后刷新所有子控件颜色（图标着色、数值文字、音乐卡文字）和分隔线颜色。
     * @param light true = 亮背景（黑字），false = 暗背景（白字）
     *
     * ★ v3.3：改成**递归**遍历。原来只处理直接子 View，
     *   而温度/风速组合按钮（「− 值 +」）是把 DockIconView 装在一个 LinearLayout 里
     *   再加进来的 → 里面的 ± 图标永远刷不到，白天模式下还是白色 → 看不见。
     */
    fun applyPalette(light: Boolean) {
        separatorColor = if (light) 0x33000000 else 0x33FFFFFF
        fusedPressPaint.color = if (light) 0x22000000 else 0x38FFFFFF
        applyPaletteDeep(this, light)
    }

    private fun applyPaletteDeep(v: android.view.View, light: Boolean) {
        when (v) {
            is DockIconView -> v.refreshTint()
            is DockValueView -> v.refreshColors()
            is DockMusicView -> v.refreshColors()
            is VolumeDockButton -> v.refreshColors()
            is FanDockButton -> v.refreshColors()
            is android.view.ViewGroup ->
                for (i in 0 until v.childCount) applyPaletteDeep(v.getChildAt(i), light)
        }
    }

    /**
     * 底色的「平均不透明度」0f..1f。
     * 渐变模式取所有色标 alpha 均值；纯色模式取 bgColor alpha。
     * 供自动反色（亮/暗字）判断使用。
     */
    fun effectiveBgAlpha(): Float {
        val colors = bgColors
        if (bgShader != null && colors != null && colors.isNotEmpty()) {
            var sum = 0
            for (c in colors) sum += Color.alpha(c)
            return sum.toFloat() / colors.size / 255f
        }
        return Color.alpha(bgColor) / 255f
    }

    /**
     * 底色「平均颜色」RGB（忽略 alpha）。渐变模式取所有色标均值。
     * 用于判断背景偏亮还是偏暗（决定黑字还是白字）。
     */
    fun effectiveBgRgb(): Int {
        val colors = bgColors
        if (bgShader != null && colors != null && colors.isNotEmpty()) {
            var r = 0; var g = 0; var b = 0
            for (c in colors) { r += Color.red(c); g += Color.green(c); b += Color.blue(c) }
            val n = colors.size
            return Color.rgb(r / n, g / n, b / n)
        }
        return Color.rgb(Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dockWidth = MeasureSpec.getSize(widthMeasureSpec)
        val dockHeight = MeasureSpec.getSize(heightMeasureSpec)

        if (lefts.size < childCount) {
            lefts = IntArray(childCount)
            rights = IntArray(childCount)
        }

        var fixedTotal = 0
        var lockedTotal = 0
        var flexIdx = -1
        var flexMin = 0
        var flexMax = 0
        for (index in 0 until childCount) {
            val itemParams = getChildAt(index).layoutParams as Lp
            when {
                itemParams.width > 0 -> lockedTotal += itemParams.width
                itemParams.flexMaxPx > 0 && flexIdx < 0 -> {
                    flexIdx = index
                    flexMin = itemParams.flexMinPx
                    flexMax = itemParams.flexMaxPx
                }
                else -> fixedTotal += itemParams.fixedWidthPx.coerceAtLeast(0)
            }
        }

        val plan = DockWidthPlan.create(dockWidth, fixedTotal, flexIdx >= 0, flexMin, flexMax, lockedTotal)

        // 用浮点累计游标，避免逐项取整造成累计误差（最后一项自动补齐尾差）
        var cursor = plan.startX
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val itemParams = child.layoutParams as Lp
            val segmentWidth = when {
                index == flexIdx -> plan.flexWidth.toFloat()
                itemParams.width > 0 -> itemParams.width * plan.lockedScale
                else -> (itemParams.fixedWidthPx * plan.fixedScale).coerceAtLeast(0f)
            }
            val left = cursor.roundToInt()
            cursor += segmentWidth
            val right = cursor.roundToInt()
            lefts[index] = left
            rights[index] = right
            val itemHeight = itemParams.height.takeIf { it > 0 }?.coerceAtMost(dockHeight) ?: dockHeight
            child.measure(
                MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(itemHeight, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(dockWidth, dockHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val left = if (index < lefts.size) lefts[index] else 0
            val right = if (index < rights.size) rights[index] else width
            val top = (height - child.measuredHeight) / 2
            child.layout(left, top, right, top + child.measuredHeight)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // ⓿ ★ v3.13.16：**毛玻璃底图**（真实抓屏模糊结果）
        //   绘制在最底层，随后再叠半透明色调层 → 这才是毛玻璃的正确层次。
        val bs = blurShader
        if (bs != null) {
            val cr = cornerRadius.coerceIn(0f, height / 2f)
            blurPaint.shader = bs
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            if (cr > 0f) canvas.drawRoundRect(rect, cr, cr, blurPaint)
            else canvas.drawRect(rect, blurPaint)
            blurPaint.shader = null
        }

        // ① 底色：★ v3.13.0 玻璃样式已移除，现在只有「渐变 / 纯色」两条路
        val gradientVisible = bgShader != null &&
            (bgColors?.any { Color.alpha(it) > 0 } == true)
        if (gradientVisible || Color.alpha(bgColor) > 0) {
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            if (gradientVisible) {
                // 渐变模式下 shader 自带颜色，bgPaint.color 仅作兜底
                bgPaint.color = Color.WHITE
            } else {
                bgPaint.color = bgColor
            }
            val cr = cornerRadius.coerceIn(0f, height / 2f)
            if (cr > 0f) canvas.drawRoundRect(rect, cr, cr, bgPaint)
            else canvas.drawRect(rect, bgPaint)
        }
        // ①.5 融合区统一按压高亮（HOME + 音乐卡共享整片点击反馈）
        if (musicHomeFused && fusedPressed) {
            val home = fusedHomeView
            val music = fusedMusicView
            if (home != null && music != null && music.right > home.left) {
                fusedRect.set(home.left.toFloat(), 0f, music.right.toFloat(), height.toFloat())
                canvas.drawRoundRect(fusedRect, 8f, 8f, fusedPressPaint)
            }
        }
        // ② 分隔线：只画音乐卡两侧，贴 Dock 边缘时也保留整根线；融合态下取消左侧分割线。
        if (!showSeparators || width < 2) return
        for (index in 0 until childCount) {
            val card = getChildAt(index)
            if (card !is DockMusicView || card.visibility != View.VISIBLE || card.width <= 0) continue

            sepPaint.color = separatorColor
            val inset = height * separatorInsetRatio
            val halfStroke = sepPaint.strokeWidth / 2f
            val leftEdge = card.left.toFloat().coerceAtLeast(halfStroke)
            val rightEdge = card.right.toFloat().coerceAtMost(width - halfStroke)
            if (!(musicHomeFused && card === fusedMusicView)) {
                canvas.drawLine(leftEdge, inset, leftEdge, height - inset, sepPaint)
            }
            canvas.drawLine(rightEdge, inset, rightEdge, height - inset, sepPaint)
            break
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams = Lp(1, false)
    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams = Lp(1, false)
    override fun generateLayoutParams(p: LayoutParams?): LayoutParams = Lp(1, false)
    override fun checkLayoutParams(p: LayoutParams?): Boolean = p is Lp
}
