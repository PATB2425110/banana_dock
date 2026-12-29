package com.car.dockbar.ui

/**
 * 灵动岛歌曲文字字段解析规则：
 * - 非音乐态：清空歌名与歌手；
 * - 帆书来源（io.dushu.car）：仅显示原始歌名（rawTitle），不传歌手，避免拼接「- 歌手」；
 * - 其他播放源：保持 rawTitle 与 rawArtist。
 */
internal object IslandSongPolicy {
    const val FANSHU_PACKAGE = "io.dushu.car"

    data class SongFields(val title: String, val artist: String)

    fun resolve(
        isMusicMode: Boolean,
        sourcePackageName: String?,
        rawTitle: String,
        rawArtist: String
    ): SongFields {
        if (!isMusicMode) return SongFields("", "")
        if (sourcePackageName == FANSHU_PACKAGE) return SongFields(rawTitle, "")
        return SongFields(rawTitle, rawArtist)
    }
}
