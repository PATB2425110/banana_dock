package com.car.dockbar.ui

/** 仅规划占用宽度，不改变图标或文字尺寸。 */
internal data class DockWidthPlan(val fixedScale: Float, val flexWidth: Int, val startX: Float) {
    companion object {
        fun create(width: Int, fixedTotal: Int, hasFlex: Boolean, flexMin: Int, flexMax: Int): DockWidthPlan {
            val w = width.coerceAtLeast(0)
            val flex = if (hasFlex) (w - fixedTotal).coerceAtLeast(0)
                .coerceIn(flexMin, flexMax).coerceAtMost(w) else 0
            val scale = if (fixedTotal > 0) (w - flex).toFloat() / fixedTotal else 1f
            // 没有固定项且存在弹性卡片时，将卡片居中。
            val start = if (hasFlex && fixedTotal == 0) (w - flex) / 2f else 0f
            return DockWidthPlan(scale, flex, start)
        }
    }
}
