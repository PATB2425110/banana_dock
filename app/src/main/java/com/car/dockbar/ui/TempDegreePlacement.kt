package com.car.dockbar.ui

/**
 * 主/副驾温度「°」符号定位计算：
 * - 将「°」从几何中心十字均分 4 份；
 * - 左下 1/4 上切割线（水平中线）对齐左侧整数数字的视觉顶沿（mainInkTopY）；
 * - 左下 1/4 右切割线（垂直中线）对齐小数（.5）的视觉最右沿（subInkRightX）；
 * - 整数温度隐藏小数文本但保留 ".5" 占位，复用同一坐标，调温时零抖动。
 */
internal object TempDegreePlacement {
    const val SUB_PLACEHOLDER = ".5"
    const val DEGREE_SYMBOL = "°"

    data class DrawOrigin(val drawX: Float, val drawBaselineY: Float)

    fun isNumericTemperature(main: String, sub: String?, unit: String?): Boolean =
        unit == DEGREE_SYMBOL && main.isNotEmpty()

    fun computeOrigin(
        mainInkTopY: Float,
        subInkRightX: Float,
        degBoundsLeft: Float,
        degBoundsTop: Float,
        degBoundsRight: Float,
        degBoundsBottom: Float
    ): DrawOrigin {
        val degCenterLocalX = (degBoundsLeft + degBoundsRight) * 0.5f
        val degCenterLocalY = (degBoundsTop + degBoundsBottom) * 0.5f
        return DrawOrigin(
            drawX = subInkRightX - degCenterLocalX,
            drawBaselineY = mainInkTopY - degCenterLocalY
        )
    }
}
