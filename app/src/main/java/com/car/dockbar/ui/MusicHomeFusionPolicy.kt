package com.car.dockbar.ui

/**
 * 音乐播放源态下「HOME + 音乐卡」融合与镜像排布策略：
 * - 仅在设置开关开启、存在活跃媒体会话、前台包名等于当前播放源包名，
 *   且 HOME 紧邻音乐卡左侧（musicIndex == homeIndex + 1）时触发融合；
 * - 融合态隐藏左侧分割线与播放/暂停键，原左线右侧显示「回到桌面」，
 *   歌曲信息右对齐贴近右侧专辑图（仅位置镜像，图片与角标像素不翻转）。
 */
internal object MusicHomeFusionPolicy {
    const val RETURN_HOME_TEXT = "回到桌面"

    enum class MusicSlot {
        RETURN_HOME_LABEL,
        ALBUM,
        TEXT_LEFT,
        TEXT_RIGHT,
        PLAY_BUTTON
    }

    fun shouldFuse(
        enabled: Boolean,
        hasSession: Boolean,
        foregroundPackage: String?,
        sourcePackage: String?,
        homeIndex: Int,
        musicIndex: Int
    ): Boolean {
        if (!enabled || !hasSession) return false
        if (foregroundPackage.isNullOrBlank() || sourcePackage.isNullOrBlank()) return false
        if (foregroundPackage != sourcePackage) return false
        return homeIndex >= 0 && musicIndex == homeIndex + 1
    }

    fun musicSlots(fused: Boolean): List<MusicSlot> = if (fused) {
        listOf(MusicSlot.RETURN_HOME_LABEL, MusicSlot.TEXT_RIGHT, MusicSlot.ALBUM)
    } else {
        listOf(MusicSlot.ALBUM, MusicSlot.TEXT_LEFT, MusicSlot.PLAY_BUTTON)
    }

    fun isPointInFusedRegion(
        x: Float,
        y: Float,
        left: Int,
        right: Int,
        height: Int
    ): Boolean = x >= left && x <= right && y >= 0f && y <= height

    fun stateChanged(
        currentFused: Boolean,
        currentHome: Any?,
        currentMusic: Any?,
        nextFused: Boolean,
        candidateHome: Any?,
        candidateMusic: Any?
    ): Boolean {
        val targetHome = if (nextFused) candidateHome else null
        val targetMusic = if (nextFused) candidateMusic else null
        return currentFused != nextFused || currentHome !== targetHome || currentMusic !== targetMusic
    }
}
