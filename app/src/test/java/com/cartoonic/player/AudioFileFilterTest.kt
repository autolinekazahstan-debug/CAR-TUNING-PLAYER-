package com.cartoonic.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFileFilterTest {
    @Test
    fun acceptsSupportedExtensionsWithoutMimeType() {
        listOf("track.mp3", "album.FLAC", "recording.wav", "song.m4a", "voice.AAC", "mix.ogg", "live.opus", "old.wma")
            .forEach { assertTrue("$it should be accepted", isSupportedAudioFile(it, null)) }
    }

    @Test
    fun acceptsAudioMimeTypeEvenWithoutKnownExtension() {
        assertTrue(isSupportedAudioFile("recording.bin", "audio/mpeg"))
    }

    @Test
    fun rejectsUnsupportedAndMissingTypes() {
        assertFalse(isSupportedAudioFile("cover.jpg", null))
        assertFalse(isSupportedAudioFile("document.mp3.txt", "text/plain"))
        assertFalse(isSupportedAudioFile(null, null))
        assertFalse(isSupportedAudioFile("track", "application/octet-stream"))
    }
}
