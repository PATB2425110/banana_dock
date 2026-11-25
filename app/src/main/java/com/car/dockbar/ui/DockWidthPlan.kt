package com.car.dockbar.ui

/** Occupied widths only. Icon and text sizes are deliberately unaffected. */
internal data class DockWidthPlan(
    val fixedScale: Float,
    val flexWidth: Int,
    val startX: Float,
    val lockedScale: Float
) {
    companion object {
        fun create(
            width: Int,
            fixedTotal: Int,
            hasFlex: Boolean,
            flexMin: Int,
            flexMax: Int,
            lockedTotal: Int = 0
        ): DockWidthPlan {
            val dockWidth = width.coerceAtLeast(0)
            val reserved = lockedTotal.coerceIn(0, dockWidth)
            val lockedScale = if (lockedTotal > reserved) reserved.toFloat() / lockedTotal else 1f
            val remaining = dockWidth - reserved
            val flex = if (hasFlex) (remaining - fixedTotal).coerceAtLeast(0)
                .coerceIn(flexMin, flexMax).coerceAtMost(remaining) else 0
            val scale = if (fixedTotal > 0) (remaining - flex).toFloat() / fixedTotal else 1f
            val start = if (hasFlex && fixedTotal == 0) (remaining - flex) / 2f else 0f
            return DockWidthPlan(scale, flex, start, lockedScale)
        }
    }
}
