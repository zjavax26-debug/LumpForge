package com.lumpforge.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivePreviewTest {
    @Test
    fun recognizesCommonAndroidAudioFormatsInsideArchiveFolders() {
        val supported = listOf(
            "sounds/pistol.wav",
            "music/theme.ogg",
            "music/theme.oga",
            "music/track.mp3",
            "music/loop.m4a",
            "music/loop.aac",
            "music/ambience.flac",
            "sounds/voice.3gp",
            "sounds/radio.amr"
        )
        supported.forEach { name ->
            assertTrue("Expected audio resource: " + name, ArchivePreviewLoader.isAudioFileName(name))
        }
    }

    @Test
    fun doesNotClassifyScriptsOrMidiAsNativeMediaPlayback() {
        val unsupported = listOf(
            "MAPINFO",
            "actors/DECORATE",
            "music/theme.mid",
            "music/theme.midi",
            "sprites/TROOA1.png",
            "fonts/game.sf2"
        )
        unsupported.forEach { name ->
            assertFalse("Unexpected native media resource: " + name, ArchivePreviewLoader.isAudioFileName(name))
        }
    }
}
