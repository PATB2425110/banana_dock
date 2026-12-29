package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IslandSongPolicyTest {

    @Test
    fun fanshuSourceOmitsArtistAndKeepsRawTitle() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "io.dushu.car",
            rawTitle = "七里香歌词",
            rawArtist = "七里香"
        )
        assertEquals(IslandSongPolicy.SongFields("七里香歌词", ""), result)
    }

    @Test
    fun fanshuSourceWithEmptyRawTitleDoesNotFallBackToArtist() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "io.dushu.car",
            rawTitle = "",
            rawArtist = "七里香"
        )
        assertEquals(IslandSongPolicy.SongFields("", ""), result)
    }

    @Test
    fun otherSourceKeepsBothRawTitleAndRawArtist() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "com.flyme.auto.music",
            rawTitle = "晴天",
            rawArtist = "周杰伦"
        )
        assertEquals(IslandSongPolicy.SongFields("晴天", "周杰伦"), result)
    }

    @Test
    fun nonMusicModeClearsBothFields() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = false,
            sourcePackageName = "com.flyme.auto.music",
            rawTitle = "晴天",
            rawArtist = "周杰伦"
        )
        assertEquals(IslandSongPolicy.SongFields("", ""), result)
    }
}
