package com.car.dockbar.ui

import androidx.annotation.DrawableRes
import com.car.dockbar.R

internal object DockControlIcons {
    @DrawableRes
    fun volume(level: Int): Int = when {
        level >= 10 -> R.drawable.ic_volume
        level >= 5 -> R.drawable.ic_volume_wave_2
        else -> R.drawable.ic_volume_wave_1
    }

    @DrawableRes
    fun seat(heatLevel: Int, ventLevel: Int, darkIcons: Boolean): Int = when {
        heatLevel in 1..3 -> seatHeat(heatLevel, darkIcons)
        ventLevel in 1..3 -> seatVent(ventLevel, darkIcons)
        else -> R.drawable.ic_seat_open
    }

    @DrawableRes
    fun seatHeat(level: Int, darkIcons: Boolean): Int = when (level) {
        1 -> if (darkIcons) R.drawable.ic_seat_hot_01_dark else R.drawable.ic_seat_hot_01
        2 -> if (darkIcons) R.drawable.ic_seat_hot_02_dark else R.drawable.ic_seat_hot_02
        3 -> if (darkIcons) R.drawable.ic_seat_hot_03_dark else R.drawable.ic_seat_hot_03
        else -> if (darkIcons) R.drawable.ic_seat_hot_off_dark else R.drawable.ic_seat_hot_off
    }

    @DrawableRes
    fun seatVent(level: Int, darkIcons: Boolean): Int = when (level) {
        1 -> if (darkIcons) R.drawable.ic_seat_feng_01_dark else R.drawable.ic_seat_feng_01
        2 -> if (darkIcons) R.drawable.ic_seat_feng_02_dark else R.drawable.ic_seat_feng_02
        3 -> if (darkIcons) R.drawable.ic_seat_feng_03_dark else R.drawable.ic_seat_feng_03
        else -> if (darkIcons) R.drawable.ic_seat_feng_off_dark else R.drawable.ic_seat_feng_off
    }
}
