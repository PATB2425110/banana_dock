package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicHomeFusionPolicyTest {

    @Test
    fun fusesOnlyWhenEnabledInPlaybackSourceAndHomeImmediatelyPrecedesMusic() {
        assertTrue(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
    }

    @Test
    fun keepsOriginalDisplayWhenSettingIsDisabled() {
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = false,
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
    }

    @Test
    fun doesNotFuseWhenHomeAndMusicAreNotAdjacent() {
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 2
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 2,
                musicIndex = 1
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = -1,
                musicIndex = 0
            )
        )
    }

    @Test
    fun doesNotFuseWithoutActiveSessionOrOutsideSourceApp() {
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = false,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                enabled = true,
                hasSession = true,
                foregroundPackage = "com.android.launcher3",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
    }

    @Test
    fun returnsCorrectElementOrderForNormalAndFusedModes() {
        assertEquals(
            listOf(
                MusicHomeFusionPolicy.MusicSlot.ALBUM,
                MusicHomeFusionPolicy.MusicSlot.TEXT_LEFT,
                MusicHomeFusionPolicy.MusicSlot.PLAY_BUTTON
            ),
            MusicHomeFusionPolicy.musicSlots(fused = false)
        )
        assertEquals(
            listOf(
                MusicHomeFusionPolicy.MusicSlot.RETURN_HOME_LABEL,
                MusicHomeFusionPolicy.MusicSlot.TEXT_RIGHT,
                MusicHomeFusionPolicy.MusicSlot.ALBUM
            ),
            MusicHomeFusionPolicy.musicSlots(fused = true)
        )
        assertEquals("回到桌面", MusicHomeFusionPolicy.RETURN_HOME_TEXT)
    }

    @Test
    fun fusedHitRegionCoversFullDockHeightAndRejectsOutOfBounds() {
        // Inside full height (even y=5 or y=155 when dockHeight=160 > 128) and across HOME/MUSIC seam
        assertTrue(MusicHomeFusionPolicy.isPointInFusedRegion(75f, 5f, 0, 500, 160))
        assertTrue(MusicHomeFusionPolicy.isPointInFusedRegion(150f, 155f, 0, 500, 160))
        assertTrue(MusicHomeFusionPolicy.isPointInFusedRegion(500f, 80f, 0, 500, 160))
        // Outside horizontally or vertically
        assertFalse(MusicHomeFusionPolicy.isPointInFusedRegion(-1f, 80f, 0, 500, 160))
        assertFalse(MusicHomeFusionPolicy.isPointInFusedRegion(501f, 80f, 0, 500, 160))
        assertFalse(MusicHomeFusionPolicy.isPointInFusedRegion(100f, -1f, 0, 500, 160))
        assertFalse(MusicHomeFusionPolicy.isPointInFusedRegion(100f, 161f, 0, 500, 160))
    }

    @Test
    fun unfusedRepeatedSyncDoesNotTriggerRedundantStateChange() {
        val home = Any()
        val music = Any()
        // Already unfused (stored refs null), candidate refs non-null -> no change needed
        assertFalse(
            MusicHomeFusionPolicy.stateChanged(
                currentFused = false,
                currentHome = null,
                currentMusic = null,
                nextFused = false,
                candidateHome = home,
                candidateMusic = music
            )
        )
        // Transition unfused -> fused -> change needed
        assertTrue(
            MusicHomeFusionPolicy.stateChanged(
                currentFused = false,
                currentHome = null,
                currentMusic = null,
                nextFused = true,
                candidateHome = home,
                candidateMusic = music
            )
        )
        // Already fused with same views -> no change needed
        assertFalse(
            MusicHomeFusionPolicy.stateChanged(
                currentFused = true,
                currentHome = home,
                currentMusic = music,
                nextFused = true,
                candidateHome = home,
                candidateMusic = music
            )
        )
    }
}
