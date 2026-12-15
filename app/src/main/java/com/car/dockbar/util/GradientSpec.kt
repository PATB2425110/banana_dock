package com.car.dockbar.util

import android.graphics.Color
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Dock 底板与设置预览共用的渐变色标。
 * 整个高度从透明顶部向浓色底部连续变化，分上下两段计算非线性 alpha：
 * 上半段使用 1.8 次幂，下半段使用 1.25 次幂，使浓色集中于底部。
 * RGB 在输入首尾颜色之间线性混合。
 */
object GradientSpec {

    /** 采样点数：越多曲线越平滑（24 段在 1080px 高度上肉眼已无折线感） */
    private const val SAMPLES = 24

    /** 上半段（通透区）爬升曲率：>1 = 起步慢 */
    private const val GAMMA_LOW = 1.8f

    /** 下半段（加浓区）爬升曲率：>1 = 收尾快 */
    private const val GAMMA_HIGH = 1.25f

    /**
     * 生成「顶部最透 → 底部最浓」的连续爬升色标数组。
     *
     * @param colors 原始色标 [起点, (中点), 终点]（长度 ≥ 2）
     * @return 长度 [SAMPLES] 的色标数组，配上等距 positions 即为整条爬升
     */
    fun verticalRampColors(colors: IntArray): IntArray {
        val n = colors.size
        val startA = Color.alpha(colors[0]).toFloat()
        val endA = Color.alpha(colors[n - 1]).toFloat()
        val midA = if (n >= 3) Color.alpha(colors[1]).toFloat() else (startA + endA) / 2f

        val out = IntArray(SAMPLES)
        for (i in 0 until SAMPLES) {
            val t = i.toFloat() / (SAMPLES - 1)
            val a = when {
                t <= 0.5f -> midA * (t / 0.5f).pow(GAMMA_LOW)
                else -> midA + (endA - midA) * ((t - 0.5f) / 0.5f).pow(GAMMA_HIGH)
            }
            val rgb = blendRgb(colors[0], colors[n - 1], t)
            out[i] = Color.argb(
                a.roundToInt().coerceIn(0, 255),
                Color.red(rgb), Color.green(rgb), Color.blue(rgb)
            )
        }
        return out
    }

    /** 等距 positions（配合 [verticalRampColors] 使用） */
    fun rampPositions(size: Int = SAMPLES): FloatArray =
        FloatArray(size) { it.toFloat() / (size - 1) }

    /** 两个 ARGB 之间按 t 线性混合 RGB（alpha 由调用方自己算） */
    private fun blendRgb(c0: Int, c1: Int, t: Float): Int {
        val r = (Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t).roundToInt().coerceIn(0, 255)
        val g = (Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
