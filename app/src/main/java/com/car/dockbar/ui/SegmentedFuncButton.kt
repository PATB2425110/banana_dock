package com.car.dockbar.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.car.dockbar.R

/**
 * 弹窗右侧功能按钮（带 1/2/3/4 段档位指示条）：
 * - count == 1：单条指示（高亮表示当前选中/开启，灰色表示未选中）
 * - count >= 2：多档位分段条（第 activeIndex 格高亮；0 档为浅灰高亮，>0 档为强调色高亮）
 */
internal class SegmentedFuncButton(
    ctx: Context,
    initialText: String,
    private val segmentCount: Int,
    minWidthPx: Int,
    minHeightPx: Int,
    textSizeSp: Float,
    barWidthPx: Int,
    barHeightPx: Int,
    barGapPx: Int,
    barCornerPx: Float,
    barTopMarginPx: Int,
    padHPx: Int,
    padVPx: Int,
    onClick: () -> Unit
) {
    val root: LinearLayout
    val label: TextView
    private val bars: List<View>

    init {
        root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_item_press)
            minimumHeight = minHeightPx
            minimumWidth = minWidthPx
            setPadding(padHPx, padVPx, padHPx, padVPx)
            isClickable = true
            setOnClickListener { onClick() }
        }
        label = TextView(ctx).apply {
            text = initialText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            typeface = AppFont.bold(ctx)
            gravity = Gravity.CENTER
            setTextColor(DockIconView.popupFg)
        }
        root.addView(
            label,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val list = ArrayList<View>(segmentCount.coerceAtLeast(0))
        if (segmentCount > 0) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (i in 0 until segmentCount) {
                val bar = View(ctx).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = barCornerPx
                        setColor(0x38FFFFFF)
                    }
                }
                list.add(bar)
                row.addView(
                    bar,
                    LinearLayout.LayoutParams(barWidthPx, barHeightPx).apply {
                        if (i > 0) marginStart = barGapPx
                    }
                )
            }
            root.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = barTopMarginPx }
            )
        }
        bars = list
    }

    fun render(text: String, activeIndex: Int, isActive: Boolean, dimmed: Boolean = false) {
        if (label.text.toString() != text) label.text = text
        root.alpha = if (dimmed) 0.45f else 1f
        if (dimmed) {
            label.setTextColor(DockIconView.popupOff)
            label.alpha = 1f
        } else {
            label.setTextColor(if (isActive) DockIconView.accentColor else DockIconView.popupFg)
            label.alpha = if (isActive) 1f else 0.85f
        }
        if (bars.isEmpty()) return

        val dimColor = (DockIconView.popupFg and 0x00FFFFFF) or 0x38000000
        val offActiveColor = (DockIconView.popupFg and 0x00FFFFFF) or 0x73000000
        if (dimmed) {
            for (bar in bars) {
                (bar.background as? GradientDrawable)?.setColor(dimColor)
            }
            return
        }
        if (segmentCount == 1) {
            val gd = bars[0].background as? GradientDrawable ?: return
            gd.setColor(if (isActive) DockIconView.accentColor else dimColor)
            return
        }
        val clamped = activeIndex.coerceIn(0, segmentCount - 1)
        for (i in 0 until segmentCount) {
            val gd = bars[i].background as? GradientDrawable ?: continue
            val color = when {
                i != clamped -> dimColor
                !isActive -> offActiveColor
                else -> DockIconView.accentColor
            }
            gd.setColor(color)
        }
    }
}
