package com.lostf1sh.pixelplayeross.data.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class SharedLinkTest {

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ?si=tracking",
            "https://m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ&t=10s",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVM",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share",
            "https://www.youtube.com/live/dQw4w9WgXcQ",
            "Check this out: https://youtu.be/dQw4w9WgXcQ.",
        ]
    )
    fun `every spelling of a YouTube video is the same link`(text: String) {
        assertEquals(
            SharedLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "youtube:dQw4w9WgXcQ"),
            SharedLink.parse(text)
        )
    }

    @Test
    fun `a playlist page is recognised, a video inside a playlist is not one`() {
        assertTrue(SharedLink.parse("https://www.youtube.com/playlist?list=PL123")!!.isPlaylist)
        assertFalse(SharedLink.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123")!!.isPlaylist)
    }

    @Test
    fun `other sites keep their own address`() {
        val link = SharedLink.parse("Listen https://soundcloud.com/artist/track?in=x#t=1")!!

        assertEquals("https://soundcloud.com/artist/track?in=x#t=1", link.url)
        assertEquals("https://soundcloud.com/artist/track?in=x", link.sourceKey)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "",
            "no link here",
            "--exec=reboot",
            "file:///sdcard/secret.mp3",
            "ftp://example.com/a.mp3",
            "https://user:password@example.com/a",
        ]
    )
    fun `anything but a plain web link is refused`(text: String) {
        assertNull(SharedLink.parse(text))
    }

    @Test
    fun `a host that only looks like YouTube is treated as any other site`() {
        assertEquals(
            "https://youtube.com.evil.test/watch?v=dQw4w9WgXcQ",
            SharedLink.parse("https://youtube.com.evil.test/watch?v=dQw4w9WgXcQ")!!.sourceKey
        )
    }
}
