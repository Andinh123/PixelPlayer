package com.lostf1sh.pixelplayeross.data.download

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YtDlpArgumentsTest {

    private fun options(format: LinkAudioFormat, quality: LinkAudioQuality) =
        YtDlpArguments.build(LinkAudioPreset(format, quality), File("work")).toMap()

    @Test
    fun `best opus and aac keep the site's own stream`() {
        val opus = options(LinkAudioFormat.OPUS, LinkAudioQuality.BEST)
        val aac = options(LinkAudioFormat.AAC, LinkAudioQuality.BEST)

        assertTrue(opus.getValue("--format")!!.startsWith("bestaudio[acodec^=opus]"))
        assertTrue(aac.getValue("--format")!!.startsWith("bestaudio[acodec^=mp4a]"))
        assertFalse("--audio-quality" in opus)
        assertFalse("--postprocessor-args" in aac)
    }

    @Test
    fun `a chosen bitrate is always encoded, even when the codec already matches`() {
        val options = options(LinkAudioFormat.OPUS, LinkAudioQuality.MEDIUM)

        assertEquals("opus", options["--audio-format"])
        assertEquals("96K", options["--audio-quality"])
        assertEquals("ExtractAudio:-c:a libopus -b:a 96k", options["--postprocessor-args"])
    }

    @Test
    fun `mp3 is encoded at every quality, and aac is saved as m4a`() {
        val rates = LinkAudioQuality.entries.map { LinkAudioPreset(LinkAudioFormat.MP3, it).bitrateKbps }

        assertEquals(listOf(320, 256, 192, 128), rates)
        assertEquals("m4a", options(LinkAudioFormat.AAC, LinkAudioQuality.HIGH)["--audio-format"])
    }

    @Test
    fun `one link never turns into a playlist`() {
        val options = options(LinkAudioFormat.MP3, LinkAudioQuality.BEST)

        assertTrue("--no-playlist" in options)
        assertEquals("1", options["--playlist-items"])
    }

    @Test
    fun `errors are reduced to their reason`() {
        val log = "WARNING: something\nERROR: [youtube] dQw4w9WgXcQ: Video unavailable. Use --foo to bar"

        assertEquals("Video unavailable", LinkDownloader.readableYtDlpError(log))
        assertNull(LinkDownloader.readableYtDlpError("Traceback"))
    }
}
