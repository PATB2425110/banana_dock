package com.car.dockbar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.PathParser
import com.car.dockbar.R
import com.car.dockbar.util.Prefs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 通用图标按钮：一个居中的 ImageView，带点击水波纹和激活态着色 */
class DockIconView @JvmOverloads constructor(
    context: Context,
    @DrawableRes iconRes: Int = 0,
    private val iconPx: Int = 26,
    /**
     * true = 保留矢量图自带的颜色（如座椅通风里的蓝色标识），只用透明度表现激活态；
     * false = 整体染成白色 / 强调色
     */
    private val preserveColors: Boolean = false,
    private val preserveClimateArrows: Boolean = false
) : FrameLayout(context) {

    companion object {
        /** 前景色（文字 / 图标基色），反色时切到黑色 */
        var fgColor: Int = Color.WHITE
        /** 次级前景（歌手等），反色时切到黑色半透明 */
        var fgColorDim: Int = 0xB3FFFFFF.toInt()
        /** OFF / 无数据 灰显色，反色时切到黑色半透明 */
        var offColor: Int = 0x99FFFFFF.toInt()
        /** 自绘图标里"未激活"的灰显色 */
        var dimColor: Int = 0x45FFFFFF
        var accentColor: Int = 0xFF4EA1FF.toInt()

        // ── ★ v3.3：弹窗专用前景色 ──────────────────────────────
        // 所有弹窗（风向 / 温度滚轮 / 空调控制 / 座椅）的底色恒为深色 bg_card，
        // **不随 Dock 栏的反色变化**。之前它们直接用 fgColor，
        // 白天模式（亮背景）时 fgColor 变黑 → 黑字掉在深色弹窗上看不见。
        // 这三个是固定值，写死白色系，不参与 setPalette()。
        var popupFg: Int = Color.WHITE
        var popupFgDim: Int = 0xB3FFFFFF.toInt()
        var popupOff: Int = 0x99FFFFFF.toInt()
    }

    val image = ImageView(context)
    private var active = false
    private var climateIconRes = -1
    /** true = 图标用外部传入的 Drawable 自绘（如风向/座椅/循环的复合图标），不再上色 */
    private var custom = false

    init {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        image.layoutParams = LayoutParams(iconPx, iconPx, Gravity.CENTER)
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        addView(image)
        if (iconRes != 0) setIconDrawable(iconRes)
        setBackgroundResource(R.drawable.bg_item_press)
        isClickable = true
        isFocusable = false
        applyTint()
    }

    fun setIcon(@DrawableRes res: Int) {
        custom = false
        setIconDrawable(res)
        applyTint()
    }

    private fun setIconDrawable(@DrawableRes res: Int) {
        if (!preserveClimateArrows) {
            image.setImageResource(res)
        } else if (climateIconRes != res) {
            climateIconRes = res
            image.setImageDrawable(if (res == 0) null else context.getDrawable(res)?.mutate())
        }
    }

    /**
     * ★ v3.13.7：运行时改图标像素尺寸（播放键跟随槽宽自适应用）。
     * 传入的 px 是「屏幕上真正看到的图标边长」，直接改 ImageView 的布局参数。
     */
    fun setIconSizePx(px: Int) {
        val lp = image.layoutParams
        if (lp.width != px || lp.height != px) {
            lp.width = px
            lp.height = px
            image.layoutParams = lp
        }
    }

    /** 用自绘 Drawable 作为图标（颜色由 Drawable 自己控制，不再染白/强调色） */
    fun setDynamic(d: android.graphics.drawable.Drawable) {
        custom = true
        climateIconRes = -1
        // ★ v3.1：先清掉颜色滤镜。
        //   init 里 applyTint() 已经给 ImageView 挂上白色 ColorFilter，
        //   而 setImageDrawable 不会自动清滤镜 → 用户自己的 App 图标被整张罩成白色。
        //   （系统 Dock 的第三方 App 图标是原色显示的。）
        image.clearColorFilter()
        image.setImageDrawable(d)
    }

    fun setActive(a: Boolean) {
        active = a
        applyTint()
    }

    /** 反色切换后重新上色（非自绘图标按当前前景色 / 强调色重新着色） */
    fun refreshTint() = applyTint()

    private fun applyTint() {
        if (custom) return
        if (preserveClimateArrows) {
            image.clearColorFilter()
            image.isActivated = Color.red(fgColor) < 128
            image.isSelected = active
            image.alpha = 1f
        } else if (preserveColors) {
            image.clearColorFilter()
            image.alpha = if (active) 1f else 0.72f
        } else {
            image.alpha = 1f
            image.setColorFilter(if (active) accentColor else fgColor)
        }
    }
}

/**
 * 音量按钮：喇叭缩到原来的 0.8，右下角用剩下的 0.2 显示媒体档位。
 */
class VolumeDockButton(context: Context, iconPx: Int) : FrameLayout(context) {
    private val icon = DockIconView(
        context,
        DockControlIcons.volume(0),
        (iconPx * 0.8f).roundToInt().coerceAtLeast(1)
    )
    private val level = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, iconPx * 0.2f * 2f)
        setTextColor(DockIconView.fgColor)
        typeface = AppFont.bold(context)
        includeFontPadding = false
        gravity = Gravity.CENTER
        text = "0"
    }

    private var shownLevel: Int = 0

    init {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setBackgroundResource(R.drawable.bg_item_press)
        isClickable = true
        isFocusable = false
        clipChildren = false
        clipToPadding = false
        icon.isClickable = false
        icon.background = null
        addView(icon, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val inset = (iconPx * 0.04f).roundToInt()
        addView(level, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = inset + 3
            bottomMargin = inset + 25
        })
    }

    fun setLevel(volume: Int) {
        if (shownLevel == volume) return
        val previousIcon = DockControlIcons.volume(shownLevel)
        val nextIcon = DockControlIcons.volume(volume)
        shownLevel = volume
        level.text = volume.toString()
        if (previousIcon != nextIcon) icon.setIcon(nextIcon)
    }

    internal fun refreshColors() {
        icon.refreshTint()
        level.setTextColor(DockIconView.fgColor)
    }
}

/**
 * 独立风速图标按钮：风扇缩到 0.8，右下角显示档位数字，AUTO 时显示蓝色 A。
 * 开启时按风速档位逐片填充（1..2→1片、3..4→2片、5..6→3片、7..8→4片、9→4片+中心；AUTO 1..5→1..5），
 * 26.0℃ 及以下用蓝色，26.5℃ 及以上用橙色。
 */
class FanDockButton(
    context: Context,
    private val iconPx: Int,
    private val outlineStyle: Boolean = false
) : FrameLayout(context) {
    private val scaledIconPx = (iconPx * 0.8f).roundToInt().coerceAtLeast(1)
    private val iconOff = DockIconView(
        context,
        if (outlineStyle) R.drawable.ic_fan_outline_off else R.drawable.ic_fan_off,
        scaledIconPx
    )
    private val bladeView = FanBladeView(context, scaledIconPx, outlineStyle)
    private val tvLevel = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, iconPx * 0.2f * 2f)
        setTextColor(DockIconView.fgColor)
        typeface = AppFont.bold(context)
        includeFontPadding = false
        gravity = Gravity.CENTER
        text = "0"
    }
    private val tvAuto = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, iconPx * 0.2f * 2f)
        setTextColor(DockIconView.accentColor)
        typeface = AppFont.bold(context)
        includeFontPadding = false
        gravity = Gravity.CENTER
        text = "A"
        visibility = GONE
    }

    private val badge = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(tvLevel, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(tvAuto, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = 2
        })
    }
    private val badgeInset = (iconPx * 0.04f).roundToInt()

    private var shownLevel: Int = -1
    private var shownAuto: Boolean = false
    private var shownStage: Int = -1
    private var shownWarm: Boolean? = null

    init {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setBackgroundResource(R.drawable.bg_item_press)
        isClickable = true
        isFocusable = false
        clipChildren = false
        clipToPadding = false
        iconOff.isClickable = false
        iconOff.background = null

        addView(iconOff, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(bladeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            marginStart = (DockEntryViewFactory.FAN_ICON_FIXED_WIDTH_PX / 2f + iconPx * 0.38f).roundToInt()
            bottomMargin = badgeInset + 25
        })
        renderFan(0, false, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0) return
        val lp = badge.layoutParams as? LayoutParams ?: return
        val targetStart = (w / 2f + iconPx * 0.38f).roundToInt()
        if (lp.marginStart != targetStart) {
            lp.marginStart = targetStart
            badge.layoutParams = lp
        }
    }

    fun renderFan(level: Int, auto: Boolean, driverTempC: Float? = null) {
        val temp = driverTempC ?: Prefs.lastDriverTempC(context)
        val warm = temp != null && temp >= 26.5f
        val nowOff = !auto && level <= 0
        val stage = when {
            nowOff -> 0
            auto -> if (level <= 0) 1 else level.coerceIn(1, 5)
            else -> ((level + 1) / 2).coerceIn(1, 5)
        }
        if (shownLevel == level && shownAuto == auto && shownStage == stage && shownWarm == warm) return
        shownLevel = level
        shownAuto = auto
        shownStage = stage
        shownWarm = warm

        val activeColor = if (warm) COLOR_ORANGE else COLOR_BLUE
        iconOff.visibility = if (nowOff) VISIBLE else GONE
        bladeView.visibility = if (nowOff) GONE else VISIBLE
        if (!nowOff) {
            bladeView.update(stage, activeColor)
        }
        tvLevel.text = when {
            level > 0 -> level.toString()
            auto -> ""
            else -> "0"
        }
        tvAuto.setTextColor(activeColor)
        tvAuto.visibility = if (auto) VISIBLE else GONE
    }

    internal fun refreshColors() {
        iconOff.refreshTint()
        bladeView.invalidate()
        tvLevel.setTextColor(DockIconView.fgColor)
        tvAuto.setTextColor(if (shownWarm == true) COLOR_ORANGE else COLOR_BLUE)
    }

    private class FanBladeView(
        ctx: Context,
        private val iconPx: Int,
        private val outlineStyle: Boolean
    ) : View(ctx) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val bladePaths = if (outlineStyle) {
            arrayOf(
                PathParser.createPathFromPathData("M37.2907,39.1381C39.5036,42.8508 40.3213,46.3752 39.5227,47.9834C38.7242,49.5916 37.9257,51.1999 30.7399,51.1999C24.5515,51.1999 22.7554,48.7875 22.7554,48.7875C22.7554,48.7875 26.7469,45.5711 29.1422,41.5505C30.633,39.0481 31.4153,35.961 31.7935,33.9864C31.9387,33.2281 32.9094,32.9401 33.3908,33.5437C34.4234,34.8383 35.9214,36.8408 37.2907,39.1381Z"), // bottom
                PathParser.createPathFromPathData("M16.0163,39.523C17.6245,40.3215 21.1488,39.5039 24.8615,37.2909C27.1588,35.9216 29.1614,34.4236 30.456,33.3911C31.0596,32.9097 30.7715,31.939 30.0132,31.7937C28.0386,31.4155 24.9515,30.6333 22.4492,29.1424C18.4286,26.7471 15.2121,22.7556 15.2121,22.7556C15.2121,22.7556 12.7998,24.5517 12.7998,30.7402C12.7998,37.9259 14.4081,38.7245 16.0163,39.523Z"), // left
                PathParser.createPathFromPathData("M26.709,24.8615C24.496,21.1488 23.6784,17.6245 24.4769,16.0163C25.2754,14.4081 26.074,12.7998 33.2597,12.7998C39.4482,12.7998 41.2442,15.2121 41.2442,15.2121C41.2442,15.2121 37.2528,18.4286 34.8574,22.4492C33.3666,24.9515 32.5844,28.0386 32.2062,30.0132C32.0609,30.7715 31.0902,31.0596 30.6088,30.456C29.5763,29.1614 28.0783,27.1588 26.709,24.8615Z"), // top
                PathParser.createPathFromPathData("M39.1381,26.7091C42.8508,24.4962 46.3752,23.6785 47.9834,24.477C49.5916,25.2756 51.1999,26.0741 51.1999,33.2599C51.1999,39.4483 48.7875,41.2444 48.7875,41.2444C48.7875,41.2444 45.5711,37.2529 41.5505,34.8576C39.0481,33.3668 35.9611,32.5845 33.9864,32.2063C33.2282,32.0611 32.9401,31.0904 33.5437,30.609C34.8383,29.5764 36.8408,28.0784 39.1381,26.7091Z")  // right
            )
        } else {
            arrayOf(
                PathParser.createPathFromPathData("M34.8,36.2 C35.8,41.5 36.5,49.5 32.5,51.8 C28.5,54.0 21.5,51.5 21.8,46.8 C22.0,43.0 26.5,42.0 28.8,37.2 Z"), // bottom
                PathParser.createPathFromPathData("M27.8,34.8 C22.5,35.8 14.5,36.5 12.2,32.5 C10.0,28.5 12.5,21.5 17.2,21.8 C21.0,22.0 22.0,26.5 26.8,28.8 Z"), // left
                PathParser.createPathFromPathData("M29.2,27.8 C28.2,22.5 27.5,14.5 31.5,12.2 C35.5,10.0 42.5,12.5 42.2,17.2 C42.0,21.0 37.5,22.0 35.2,26.8 Z"), // top
                PathParser.createPathFromPathData("M36.2,29.2 C41.5,28.2 49.5,27.5 51.8,31.5 C54.0,35.5 51.5,42.5 46.8,42.2 C43.0,42.0 42.0,37.5 37.2,35.2 Z")  // right
            )
        }
        private val hubPath: Path = PathParser.createPathFromPathData(
            if (outlineStyle) "M32,29.5 A2.5,2.5 0 1,1 32,34.5 A2.5,2.5 0 1,1 32,29.5 Z"
            else "M32,27.5 A4.5,4.5 0 1,1 32,36.5 A4.5,4.5 0 1,1 32,27.5 Z"
        )

        private var stage = 1
        private var fillColor = COLOR_BLUE

        fun update(newStage: Int, newColor: Int) {
            if (stage == newStage && fillColor == newColor) return
            stage = newStage
            fillColor = newColor
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val scale = iconPx / 64f
            val left = (width - iconPx) / 2f
            val top = (height - iconPx) / 2f
            val fg = DockIconView.fgColor
            strokePaint.color = (fg and 0x00FFFFFF) or (((Color.alpha(fg) * 0.9f).roundToInt().coerceIn(0, 255)) shl 24)
            fillPaint.color = fillColor

            canvas.save()
            canvas.translate(left, top)
            canvas.scale(scale, scale)
            for (i in bladePaths.indices) {
                val p = bladePaths[i]
                if (i < stage) canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, strokePaint)
            }
            if (stage >= 5) {
                canvas.drawPath(hubPath, fillPaint)
            }
            if (!outlineStyle || stage >= 5) {
                canvas.drawPath(hubPath, strokePaint)
            }
            canvas.restore()
        }
    }

    companion object {
        private const val COLOR_BLUE = 0xFF38BDF8.toInt()
        private const val COLOR_ORANGE = 0xFFFF8A00.toInt()
    }
}

/**
 * Dock 上的数值显示：大号主值 + 可选小号副值 + 可选小号单位。
 *
 * 温度：22 .5 °
 * 风速：3 档   /   自动：3 A（A 用强调色）
 * 没数据时显示 "--"
 */
class DockValueView @JvmOverloads constructor(
    context: Context,
    private val mainPx: Float = 25f,
    private val subPx: Float = 16f,
    private val unitPx: Float = 12f
) : LinearLayout(context) {

    private val tvMain = TextView(context)
    private val tvSub = TextView(context)
    private val tvUnit = TextView(context)
    private val degreePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = AppFont.bold(context)
        textSize = unitPx
    }
    private val mainTextBounds = Rect()
    private val subTextBounds = Rect()
    private val degreeTextBounds = Rect()

    /** 上次渲染的灰显 / 强调色状态，换色时按它重刷颜色 */
    private var lastMuted = false
    private var lastUnitAccent = false
    /** true = 数值温度模式（22.5° / 22°），在 dispatchDraw 按十字四分规则叠加绘制 ° */
    private var drawDegreeOverlay = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setBackgroundResource(R.drawable.bg_item_press)
        isClickable = true
        isFocusable = false
        clipChildren = false
        clipToPadding = false

        listOf(tvMain to mainPx, tvSub to subPx, tvUnit to unitPx).forEach { (tv, size) ->
            tv.includeFontPadding = false
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            tv.setTextColor(DockIconView.fgColor)
            tv.typeface = AppFont.bold(context)
            tv.gravity = Gravity.CENTER
            addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }

        // 副值下沉成下标，单位符号略微上浮（非温度模式如风速使用）
        tvSub.setPadding(0, (mainPx * 0.30f).toInt(), 0, 0)
        tvUnit.setPadding(1, (mainPx * 0.06f).toInt(), 0, 0)
        tvUnit.alpha = 0.85f

        renderEmpty()
    }

    fun render(main: String, sub: String?, unit: String?, unitAccent: Boolean = false, muted: Boolean = false) {
        lastMuted = muted
        lastUnitAccent = unitAccent
        val isTempDegree = TempDegreePlacement.isNumericTemperature(main, sub, unit)
        drawDegreeOverlay = isTempDegree
        tvMain.text = main
        if (isTempDegree) {
            if (sub.isNullOrEmpty()) {
                // 整数温度隐藏小数文本但保留 ".5" 占位，让 ° 保持在有小数点时的同一 1/4 坐标
                tvSub.text = TempDegreePlacement.SUB_PLACEHOLDER
                tvSub.visibility = View.INVISIBLE
            } else {
                tvSub.text = sub
                tvSub.visibility = View.VISIBLE
            }
            tvUnit.visibility = View.GONE
        } else {
            setPart(tvSub, sub)
            setPart(tvUnit, unit)
        }
        applyTextColors()
        invalidate()
    }

    /** 反色切换后按当前内容重刷文字颜色，不改内容 */
    fun refreshColors() {
        applyTextColors()
        invalidate()
    }

    private fun applyTextColors() {
        val mutedColor = if (lastMuted) DockIconView.offColor else DockIconView.fgColor
        val mutedAlpha = if (lastMuted) 0.45f else 1f
        tvMain.setTextColor(mutedColor)
        tvMain.alpha = mutedAlpha
        tvSub.setTextColor(mutedColor)
        tvSub.alpha = mutedAlpha
        val unitColor = when {
            lastMuted -> DockIconView.offColor
            lastUnitAccent -> DockIconView.accentColor
            else -> DockIconView.fgColor
        }
        val unitAlpha = when {
            lastMuted -> 0.45f
            lastUnitAccent -> 1f
            else -> 0.85f
        }
        tvUnit.setTextColor(unitColor)
        tvUnit.alpha = unitAlpha
        degreePaint.color = unitColor
        degreePaint.alpha = (Color.alpha(unitColor) * unitAlpha).roundToInt().coerceIn(0, 255)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!drawDegreeOverlay) return
        val mainStr = tvMain.text?.toString().orEmpty()
        if (mainStr.isEmpty() || tvMain.width <= 0 || tvSub.width <= 0) return

        val mainBaseline = tvMain.baseline
        if (mainBaseline < 0) return
        tvMain.paint.getTextBounds(mainStr, 0, mainStr.length, mainTextBounds)
        val mainInkTopY = tvMain.top + mainBaseline + mainTextBounds.top.toFloat()

        val subStr = tvSub.text?.toString().orEmpty().ifEmpty { TempDegreePlacement.SUB_PLACEHOLDER }
        tvSub.paint.getTextBounds(subStr, 0, subStr.length, subTextBounds)
        val subLineLeft = tvSub.layout?.getLineLeft(0)
            ?: ((tvSub.width - tvSub.paddingLeft - tvSub.paddingRight - tvSub.paint.measureText(subStr)) * 0.5f)
        val subInkRightX = tvSub.left + tvSub.paddingLeft + subLineLeft + subTextBounds.right.toFloat()

        degreePaint.getTextBounds(TempDegreePlacement.DEGREE_SYMBOL, 0, 1, degreeTextBounds)
        val origin = TempDegreePlacement.computeOrigin(
            mainInkTopY = mainInkTopY,
            subInkRightX = subInkRightX,
            degBoundsLeft = degreeTextBounds.left.toFloat(),
            degBoundsTop = degreeTextBounds.top.toFloat(),
            degBoundsRight = degreeTextBounds.right.toFloat(),
            degBoundsBottom = degreeTextBounds.bottom.toFloat()
        )
        canvas.drawText(TempDegreePlacement.DEGREE_SYMBOL, origin.drawX, origin.drawBaselineY, degreePaint)
    }

    private fun setPart(tv: TextView, text: String?) {
        if (text.isNullOrEmpty()) tv.visibility = View.GONE
        else {
            tv.text = text
            tv.visibility = View.VISIBLE
        }
    }

    fun renderEmpty() {
        drawDegreeOverlay = false
        tvMain.text = "--"
        tvSub.visibility = View.GONE
        tvUnit.visibility = View.GONE
        invalidate()
    }

    /** 温度：22.5°；达到极值显示 HI/LO；空调关闭时保留温度并整体灰显 */
    fun renderTemp(temp: Float?, muted: Boolean = false) {
        if (temp == null) {
            // 没有可恢复的历史温度时用未知占位符，不把「无数据」误显示成空调 OFF。
            render("--", null, null, muted = true)
            return
        }
        val max = Prefs.tempMaxC(context)
        val min = Prefs.tempMinC(context)
        if (temp >= max) {
            render("HI", null, null, unitAccent = !muted, muted = muted)
            return
        }
        if (temp <= min) {
            render("LO", null, null, unitAccent = !muted, muted = muted)
            return
        }
        val whole = kotlin.math.floor(temp).toInt()
        val frac = Math.round((temp - whole) * 10)
        render(whole.toString(), if (frac == 0) null else ".$frac", "°", muted = muted)
    }

    /** 风速：AUTO 档显示「AUTO」；手动显示「n 档」；0 档（关）显示 OFF */
    /**
     * 风速显示。
     *
     * ★ v1.4.85：AUTO 模式下按 [DockValueView] 的设计注释显示「**档位 + A**」
     *   （原文：「风速：3 档 / 自动：3 A（A 用强调色）」）——
     *   大号主值 = 当前 AUTO 风道档位（1..5），蓝色小字 A = AUTO 标记。
     *   之前写成 `render("AUTO", null, null)`，只显示 AUTO 字样、看不到是第几档
     *   （用户反馈「AUTO 图标旁边应该加一个档位显示」）。
     *   读不到档位（level<=0）时才退回纯 "AUTO"。
     */
    fun renderFan(level: Int, auto: Boolean) {
        if (auto) {
            if (level > 0) {
                render(level.toString(), null, "A", unitAccent = true)
            } else {
                render("AUTO", null, null, unitAccent = true)
            }
            return
        }
        if (level <= 0) {
            render("OFF", null, null, muted = true)
            return
        }
        render(level.toString(), null, "档")
    }
}

/**
 * 音乐信息卡片：封面 + 歌名 + 歌手（仅 2 行文字）+ 播放/暂停
 */
class DockMusicView @JvmOverloads constructor(
    context: Context,
    private val barHeightPx: Int = 40,
    private val textScale: Float = 1f,
    private val iconScale: Float = 1f
) : LinearLayout(context) {

    val album: ImageView = RoundedAlbumImageView(context, ALBUM_CORNER_RADIUS_PX)
    val noteOverlay = ImageView(context)
    private val titleView = PingPongTitleView(context)
    val tvTitle: TextView = titleView
    val tvArtist = TextView(context)
    private val sourceIcon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        imageAlpha = 255
    }
    private val sourceBadge = FrameLayout(context).apply {
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        // ★ 2026-11-28：黑色圆形底已移除（用户要求"直接把黑底去了"）——
        //   角标只显示应用图标本体，直接叠在专辑封面右下角。
    }
    private var badgePackageName: String? = null
    private var isEmptyState = false
    private var playbackSourceMode = false

    /** 封面容器：背景随渲染状态切换 —— 有封面垫原紫粉渐变，无封面（音符态）透明 */
    private lateinit var albumFrame: FrameLayout
    private lateinit var textCol: LinearLayout
    val tvReturnHome = TextView(context)

    /** ★ v3.13.11：当前生效的字号缓存（避免每次 onMeasure 都 setTextSize 触发 requestLayout 死循环） */
    private var curTitlePx = -1f
    private var curArtistPx = -1f
    private var curReturnHomePx = -1f
    private var curFusedTitleMaxW = -1
    // ★ v3.13.2：用户反馈「放大后还是很小」→ 定位到根因不是按钮容器，
    //   而是 ic_pause / ic_play 矢量图自带大片空白边距（56×56 viewport 里
    //   图形只占 35% 宽），FIT_CENTER 按整个 viewport 缩放 → 放大倍数被空白吃掉。
    //   已把两个 drawable 的 viewport 裁到图形边界（图形铺满画布），
    //   现在这里的 px 就是**屏幕上真正看到的像素高**。
    //   18px 基准 × 1.8 倍 = 32px 实际可见高度（之前 1.8 倍时只有约 18px 可见）。
    val btnPlay = DockIconView(context, R.drawable.ic_pause, (18 * 1.8f * iconScale).toInt())

    // 专辑图：原 0.80× 缩到 0.7×（即 0.56× 栏高），左移腾出空间给歌曲信息
    private val albumSize = (barHeightPx * 0.80f * 0.7f).toInt().coerceAtLeast(8)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setBackgroundResource(R.drawable.bg_item_press)
        isClickable = true
        val rightPadding = (10 * textScale).toInt().coerceIn(0, SIDE_GAP_PX)
        setPadding(SIDE_GAP_PX, 0, rightPadding, 0)

        // 封面（占位是紫粉渐变 + 音符）
        // ★ 2026-11-28：无封面（无来源）时背景透明只显示音符，不再垫紫粉渐变；
        //   有封面时恢复原渐变底（被位图盖住，保持原状）。背景随渲染状态切换，见 render/renderEmpty。
        albumFrame = FrameLayout(context)
        albumFrame.addView(
            album, FrameLayout.LayoutParams(albumSize, albumSize, Gravity.CENTER)
                .apply { album.scaleType = ImageView.ScaleType.CENTER_CROP }
        )
        albumFrame.addView(
            noteOverlay, FrameLayout.LayoutParams(
                (albumSize * 0.55f).toInt(),
                (albumSize * 0.55f).toInt(),
                Gravity.CENTER
            )
        )
        noteOverlay.setImageResource(R.drawable.ic_music_note)
        noteOverlay.setColorFilter(DockIconView.fgColor)
        val badgeSize = SOURCE_BADGE_SIZE_PX.coerceAtMost(albumSize)
        // 媒体来源图标贴在专辑图的右下角（右边、下边都不留内缩）。
        // 黑底圆已移除：只显示应用图标本体。
        val badgeInset = 0
        // ★ 2026-11-28：用户指定图标尺寸 18px。
        val sourceIconSize = 18
        sourceBadge.addView(
            sourceIcon,
            FrameLayout.LayoutParams(sourceIconSize, sourceIconSize, Gravity.CENTER)
        )
        albumFrame.addView(
            sourceBadge,
            FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = badgeInset
                bottomMargin = badgeInset
            }
        )

        // 融合态「回到桌面」文字（显示在原左侧分割线的右侧）
        tvReturnHome.includeFontPadding = false
        tvReturnHome.setTextSize(TypedValue.COMPLEX_UNIT_PX, RETURN_HOME_MIN_PX * textScale)
        tvReturnHome.setTextColor(DockIconView.fgColor)
        tvReturnHome.typeface = AppFont.bold(context)
        tvReturnHome.maxLines = 1
        tvReturnHome.gravity = Gravity.CENTER_VERTICAL
        tvReturnHome.text = MusicHomeFusionPolicy.RETURN_HOME_TEXT
        tvReturnHome.visibility = View.GONE

        // 文字列
        textCol = LinearLayout(context)
        textCol.orientation = VERTICAL
        textCol.gravity = Gravity.CENTER_VERTICAL

        tvTitle.includeFontPadding = false
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * textScale)
        tvTitle.setTextColor(DockIconView.fgColor)
        tvTitle.typeface = AppFont.bold(context)
        tvTitle.maxLines = 1
        tvTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        tvTitle.text = ""

        tvArtist.includeFontPadding = false
        tvArtist.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * textScale)
        tvArtist.setTextColor(DockIconView.fgColorDim)
        tvArtist.typeface = AppFont.regular(context)
        tvArtist.maxLines = 1
        tvArtist.ellipsize = android.text.TextUtils.TruncateAt.END
        tvArtist.text = ""

        textCol.addView(tvTitle, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        textCol.addView(
            tvArtist, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (2 * textScale).toInt()
            }
        )

        rebuildChildrenForMode()
        renderEmpty()
    }

    /** 切换常规态 / 音乐播放源融合镜像态（仅位置镜像，封面图与角标像素保持正向不翻转） */
    fun setPlaybackSourceMode(active: Boolean) {
        if (playbackSourceMode == active) return
        playbackSourceMode = active
        rebuildChildrenForMode()
        requestLayout()
        invalidate()
    }

    private fun rebuildChildrenForMode() {
        removeAllViews()
        val rightPadding = if (playbackSourceMode) {
            SIDE_GAP_PX
        } else {
            (10 * textScale).toInt().coerceIn(0, SIDE_GAP_PX)
        }
        setPadding(SIDE_GAP_PX, 0, rightPadding, 0)

        val artTextGap = (9 * iconScale).toInt()
        for (slot in MusicHomeFusionPolicy.musicSlots(playbackSourceMode)) {
            when (slot) {
                MusicHomeFusionPolicy.MusicSlot.RETURN_HOME_LABEL -> {
                    tvReturnHome.visibility = View.VISIBLE
                    addView(tvReturnHome, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = (12 * textScale).toInt()
                    })
                }
                MusicHomeFusionPolicy.MusicSlot.ALBUM -> {
                    addView(albumFrame, LayoutParams(albumSize, albumSize).apply {
                        marginEnd = if (playbackSourceMode) 0 else artTextGap
                    })
                }
                MusicHomeFusionPolicy.MusicSlot.TEXT_LEFT -> {
                    textCol.gravity = Gravity.CENTER_VERTICAL
                    titleView.pingPongEnabled = false
                    tvTitle.ellipsize = android.text.TextUtils.TruncateAt.END
                    tvTitle.maxWidth = Int.MAX_VALUE
                    curFusedTitleMaxW = -1
                    tvTitle.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                    tvTitle.gravity = if (isEmptyState) Gravity.CENTER else Gravity.START
                    tvArtist.gravity = Gravity.START
                    addView(textCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                }
                MusicHomeFusionPolicy.MusicSlot.TEXT_RIGHT -> {
                    textCol.gravity = Gravity.CENTER_VERTICAL or Gravity.END
                    tvTitle.ellipsize = null
                    titleView.pingPongEnabled = true
                    tvTitle.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                    curFusedTitleMaxW = -1
                    tvTitle.gravity = Gravity.END
                    tvArtist.gravity = Gravity.END
                    addView(textCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = artTextGap
                    })
                }
                MusicHomeFusionPolicy.MusicSlot.PLAY_BUTTON -> {
                    btnPlay.visibility = if (isEmptyState) View.INVISIBLE else View.VISIBLE
                    addView(btnPlay, LayoutParams(0, LayoutParams.MATCH_PARENT).apply {
                        marginStart = (6 * iconScale).toInt()
                    })
                }
            }
        }
        if (playbackSourceMode) {
            btnPlay.visibility = View.GONE
        } else {
            tvReturnHome.visibility = View.GONE
        }
    }

    /**
     * ★ v3.13.8：播放键**随音乐卡宽度线性伸缩**（用户指定规格）：
     *   卡宽 295px（下限）→ 图标 32px / 热区 70px
     *   卡宽 500px（上限）→ 图标 50px / 热区 100px
     *   中间线性插值；图标另兜一层「不被卡片高度裁掉」的保护。
     * 热区宽度始终 ≥ 图标 + 12px 余量。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cardW = MeasureSpec.getSize(widthMeasureSpec)
        val cardH = MeasureSpec.getSize(heightMeasureSpec)
        if (!playbackSourceMode) {
            val iconPx = lerp(cardW, PLAY_ICON_MIN_PX, PLAY_ICON_MAX_PX)
                .coerceAtMost((cardH - 12).coerceAtLeast(20))
            btnPlay.setIconSizePx(iconPx)
            val hotW = lerp(cardW, PLAY_HOT_MIN_PX, PLAY_HOT_MAX_PX)
                .coerceAtLeast(iconPx + 12)
            // 先把宽度写进 LayoutParams 再交给 LinearLayout 测量，
            // 这样布局/边距都由 LinearLayout 正常处理（保留 marginStart）。
            btnPlay.layoutParams = btnPlay.layoutParams.apply { width = hotW }
        }
        // ★ v3.13.11：歌名 / 歌手字号随音乐卡宽度自动增加（用户指定）
        //   歌名 295px→14px、500px→20px；歌手 295px→11px、500px→14px（线性）
        //   ※ setTextSize 每次调用都会 requestLayout，必须「值变了才设」，
        //     否则在 onMeasure 里会陷入 measure → requestLayout → measure 死循环。
        val titlePx = lerp(cardW, TITLE_MIN_PX, TITLE_MAX_PX) * (if (isEmptyState) 0.95f else 1f) * textScale
        if (curTitlePx != titlePx) {
            curTitlePx = titlePx
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
        }
        if (playbackSourceMode) {
            // 融合态歌曲名最多显示 5 个中文字符宽度，超出时左右往复滚动
            val fiveCjkW = ceil(tvTitle.paint.measureText(FUSED_TITLE_SAMPLE_CJK)).toInt().coerceAtLeast(1)
            if (curFusedTitleMaxW != fiveCjkW) {
                curFusedTitleMaxW = fiveCjkW
                tvTitle.maxWidth = fiveCjkW
            }
        }
        val artistPx = lerp(cardW, ARTIST_MIN_PX, ARTIST_MAX_PX) * textScale
        if (curArtistPx != artistPx) {
            curArtistPx = artistPx
            tvArtist.setTextSize(TypedValue.COMPLEX_UNIT_PX, artistPx)
        }
        val returnHomePx = lerp(cardW, RETURN_HOME_MIN_PX, RETURN_HOME_MAX_PX) * textScale
        if (curReturnHomePx != returnHomePx) {
            curReturnHomePx = returnHomePx
            tvReturnHome.setTextSize(TypedValue.COMPLEX_UNIT_PX, returnHomePx)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** 卡宽 [cardW] 在 [CARD_MIN_WIDTH_PX, CARD_MAX_WIDTH_PX] 区间线性插值到 [vMin, vMax] */
    private fun lerp(cardW: Int, vMin: Int, vMax: Int): Int {
        val t = ((cardW - CARD_MIN_WIDTH_PX).toFloat() /
            (CARD_MAX_WIDTH_PX - CARD_MIN_WIDTH_PX)).coerceIn(0f, 1f)
        return (vMin + t * (vMax - vMin)).roundToInt()
    }

    fun renderEmpty() {
        val changed = !isEmptyState
        isEmptyState = true
        album.visibility = View.GONE
        noteOverlay.visibility = View.VISIBLE
        // ★ 无来源（无封面）：背景透明，只显示音符，不再垫紫粉渐变
        albumFrame.background = null
        updateSourceBadge(null)
        tvTitle.text = "暂无播放"
        tvTitle.gravity = if (playbackSourceMode) Gravity.END else Gravity.CENTER
        tvArtist.text = ""
        tvArtist.visibility = View.GONE
        btnPlay.visibility = if (playbackSourceMode) View.GONE else View.INVISIBLE
        if (changed) requestLayout()
    }

    private fun updateSourceBadge(packageName: String?) {
        val source = packageName?.takeIf { it.isNotBlank() }
        if (badgePackageName == source) return
        badgePackageName = source
        val icon = when (source) {
            null -> null
            "io.dushu.car" -> context.getDrawable(R.drawable.ic_carplay_source)
            else -> runCatching { context.packageManager.getApplicationIcon(source) }.getOrNull()
        }
        sourceIcon.setImageDrawable(icon)
        sourceBadge.visibility = if (icon != null) View.VISIBLE else View.GONE
    }

    private class PingPongTitleView(context: Context) : TextView(context) {
        var pingPongEnabled: Boolean = false
            set(value) {
                if (field == value) return
                field = value
                resetMarquee()
                syncMarquee()
                invalidate()
            }

        private var marqueeOffset = 0f
        private var marqueeMaxScroll = 0f
        private var marqueeDir = 1
        private var marqueePauseSec = MARQUEE_PAUSE_SEC
        private var lastFrameNanos = 0L
        private var marqueeRunning = false
        private val choreographer = Choreographer.getInstance()
        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!marqueeRunning) return
                val dt = if (lastFrameNanos == 0L) {
                    1f / 60f
                } else {
                    ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNanos = frameTimeNanos
                if (marqueeMaxScroll > 1f) {
                    if (marqueePauseSec > 0f) {
                        marqueePauseSec = (marqueePauseSec - dt).coerceAtLeast(0f)
                    } else {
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
                    invalidate()
                    choreographer.postFrameCallback(this)
                } else {
                    stopMarquee()
                }
            }
        }

        private fun resetMarquee() {
            marqueeOffset = 0f
            marqueeDir = 1
            marqueePauseSec = MARQUEE_PAUSE_SEC
        }

        private fun recomputeScroll() {
            val contentW = (width - paddingLeft - paddingRight).coerceAtLeast(0)
            val rawW = if (text.isNullOrEmpty()) 0f else paint.measureText(text.toString())
            marqueeMaxScroll = if (pingPongEnabled && contentW > 0) {
                (rawW - contentW).coerceAtLeast(0f)
            } else {
                0f
            }
            if (marqueeMaxScroll <= 1f) {
                marqueeOffset = 0f
            } else {
                marqueeOffset = marqueeOffset.coerceIn(0f, marqueeMaxScroll)
            }
        }

        private fun syncMarquee() {
            recomputeScroll()
            val shouldRun = pingPongEnabled && isAttachedToWindow && visibility == View.VISIBLE && marqueeMaxScroll > 1f
            if (shouldRun) {
                if (!marqueeRunning) {
                    marqueeRunning = true
                    lastFrameNanos = 0L
                    choreographer.postFrameCallback(frameCallback)
                }
            } else {
                stopMarquee()
            }
        }

        private fun stopMarquee() {
            if (marqueeRunning) {
                marqueeRunning = false
                choreographer.removeFrameCallback(frameCallback)
                lastFrameNanos = 0L
            }
        }

        override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
            super.onTextChanged(text, start, lengthBefore, lengthAfter)
            resetMarquee()
            syncMarquee()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            syncMarquee()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            syncMarquee()
        }

        override fun onDetachedFromWindow() {
            stopMarquee()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            if (!pingPongEnabled || marqueeMaxScroll <= 1f) {
                super.onDraw(canvas)
                return
            }
            val label = text?.toString().orEmpty()
            if (label.isEmpty()) return
            paint.color = currentTextColor
            val leftClip = paddingLeft.toFloat()
            val rightClip = (width - paddingRight).toFloat()
            val centerY = paddingTop + (height - paddingTop - paddingBottom) * 0.5f
            val baseline = centerY - (paint.ascent() + paint.descent()) * 0.5f
            canvas.save()
            canvas.clipRect(leftClip, 0f, rightClip, height.toFloat())
            canvas.drawText(label, leftClip - marqueeOffset, baseline, paint)
            canvas.restore()
        }

        companion object {
            private const val MARQUEE_SPEED_PX_PER_SEC = 36f
            private const val MARQUEE_PAUSE_SEC = 1.2f
        }
    }

    private class RoundedAlbumImageView(
        context: Context,
        private val cornerRadiusPx: Float
    ) : ImageView(context) {
        private val clipPath = Path()
        private val clipRect = RectF()

        init {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val r = cornerRadiusPx.coerceAtMost(minOf(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
            clipToOutline = true
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            clipRect.set(0f, 0f, w.toFloat(), h.toFloat())
            val r = cornerRadiusPx.coerceAtMost(minOf(w, h) / 2f)
            clipPath.reset()
            clipPath.addRoundRect(clipRect, r, r, Path.Direction.CW)
        }

        override fun onDraw(canvas: Canvas) {
            val save = canvas.save()
            canvas.clipPath(clipPath)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
        }
    }

    companion object {
        private const val SIDE_GAP_PX = 15
        private const val SOURCE_BADGE_SIZE_PX = 30
        const val ALBUM_CORNER_RADIUS_PX = 18f

        /** ★ v3.13.9：播放键自适应规格（px），用户指定 ——
         *  卡宽 295 → 图标 32 / 热区 70；卡宽 500 → 图标 40 / 热区 100，中间线性
         *  （v3.13.8 时图标上限是 50，v3.13.9 改 40） */
        const val CARD_MIN_WIDTH_PX = 295
        const val CARD_MAX_WIDTH_PX = 500
        const val PLAY_ICON_MIN_PX = 32
        const val PLAY_ICON_MAX_PX = 40
        const val PLAY_HOT_MIN_PX = 70
        const val PLAY_HOT_MAX_PX = 100

        /** ★ v3.13.11：歌名 / 歌手字号随卡宽线性伸缩（px，用户指定） */
        const val TITLE_MIN_PX = 14
        const val TITLE_MAX_PX = 20
        const val ARTIST_MIN_PX = 11
        const val ARTIST_MAX_PX = 14
        const val RETURN_HOME_MIN_PX = 16
        const val RETURN_HOME_MAX_PX = 22
        private const val FUSED_TITLE_SAMPLE_CJK = "汉汉汉汉汉"
    }

    /** 反色切换后重刷歌名 / 歌手 / 音符占位 / 播放键颜色，不改内容 */
    fun refreshColors() {
        tvTitle.setTextColor(DockIconView.fgColor)
        tvArtist.setTextColor(DockIconView.fgColorDim)
        tvReturnHome.setTextColor(DockIconView.fgColor)
        noteOverlay.setColorFilter(DockIconView.fgColor)
        btnPlay.refreshTint()
    }

    fun render(
        title: String,
        artist: String,
        art: android.graphics.Bitmap?,
        playing: Boolean,
        sourcePackageName: String?
    ) {
        if (art != null) {
            album.setImageBitmap(art)
            album.visibility = View.VISIBLE
            noteOverlay.visibility = View.GONE
            // 有封面：恢复原紫粉渐变底（被位图盖住，保持原状）
            if (albumFrame.background == null) {
                albumFrame.background = androidx.core.content.ContextCompat.getDrawable(
                    context, R.drawable.bg_album
                )
            }
        } else {
            album.setImageDrawable(null)
            album.visibility = View.GONE
            noteOverlay.visibility = View.VISIBLE
            // ★ 无封面（无来源）：背景透明，只显示音符
            albumFrame.background = null
        }
        val changed = isEmptyState
        isEmptyState = false
        updateSourceBadge(sourcePackageName)
        tvTitle.gravity = if (playbackSourceMode) Gravity.END else Gravity.START
        tvArtist.gravity = if (playbackSourceMode) Gravity.END else Gravity.START
        tvTitle.text = title.ifBlank { "未知曲目" }
        tvArtist.visibility = View.VISIBLE
        tvArtist.text = artist.ifBlank { "—" }
        btnPlay.visibility = if (playbackSourceMode) View.GONE else View.VISIBLE
        btnPlay.setIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        if (changed) requestLayout()
    }
}
