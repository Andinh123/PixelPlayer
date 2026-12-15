package com.lostf1sh.pixelplayeross.data.download

import com.yausername.youtubedl_android.YoutubeDLException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YouTubeSearchTest {

    private val video = YouTubeVideo("dQw4w9WgXcQ", "Song", "Channel", 213_000L, 5L)
    private val engine = mockk<YtDlpEngine>()
    private val search = YouTubeSearch(engine)

    @Test
    fun `results are read, without live streams and repeats`() {
        val json = """WARNING: something
            {"entries": [
              {"id": "dQw4w9WgXcQ", "title": "Song", "channel": "Channel", "duration": 213.0, "view_count": 5},
              {"id": "dQw4w9WgXcQ", "title": "Song", "channel": "Channel", "duration": 213.0, "view_count": 5},
              {"id": "aaaaaaaaaaa", "title": "Radio", "channel": "Live", "duration": null},
              {"id": "bbbbbbbbbbb", "title": "Other", "channel": null, "uploader": "Someone", "duration": 61, "view_count": null}
            ]}"""

        assertEquals(
            listOf(video, YouTubeVideo("bbbbbbbbbbb", "Other", "Someone", 61_000L, null)),
            YouTubeSearch.parseResults(json)
        )
        assertEquals(emptyList<YouTubeVideo>(), YouTubeSearch.parseResults(""))
    }

    @Test
    fun `a video is downloaded under the same key as a shared link to it`() {
        assertEquals(SharedLink.parse("https://youtu.be/dQw4w9WgXcQ?si=x"), video.link)
    }

    @Test
    fun `what is typed can't become an option`() = runTest {
        coEvery { engine.query(any(), any()) } returns "{}"
        search.search("--exec reboot")
        coVerify { engine.query("ytsearch25:--exec reboot", any()) }
    }

    @Test
    fun `an address is asked for once while it works`() = runTest {
        val expires = System.currentTimeMillis() / 1000 + 3600
        coEvery { engine.query(any(), any()) } returns "https://host/videoplayback?expire=$expires&x=1\n"

        assertEquals(search.audioUrl(video), search.audioUrl(video))

        coVerify(exactly = 1) { engine.query(video.link.url, any()) }
    }

    @Test
    fun `an address is good until shortly before it expires`() {
        val url = "https://host/videoplayback?expire=10000"
        assertTrue(YouTubeSearch.isStillGood(url, now = 9_000_000L))
        assertFalse(YouTubeSearch.isStillGood(url, now = 9_900_000L))
        assertFalse(YouTubeSearch.isStillGood("https://host/a", now = 0L))
    }

    @Test
    fun `the reason YouTube gives is passed on`() = runTest {
        coEvery { engine.query(any(), any()) } throws
            YoutubeDLException("ERROR: [youtube] dQw4w9WgXcQ: Video unavailable")

        val error = runCatching { search.audioUrl(video) }.exceptionOrNull()

        assertEquals("Video unavailable", (error as YouTubeException).reason)
    }
}
