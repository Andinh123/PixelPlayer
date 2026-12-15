package com.lostf1sh.pixelplayeross.data.download

import com.lostf1sh.pixelplayeross.data.download.YouTubeLimit.Refusal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class YouTubeLimitTest {

    @Test
    fun `each wait is longer than the one before, up to four hours`() {
        assertEquals(listOf(30L, 60L, 120L, 240L, 240L), (0..4).map { YouTubeLimit.waitAfter(it) / 60_000L })
        assertEquals(240L, YouTubeLimit.waitAfter(1_000) / 60_000L)
    }

    private fun refusalIn(log: String) =
        YouTubeLimit.refusalIn(LinkDownloader.readableYtDlpError("ERROR: [youtube] dQw4w9WgXcQ: $log")!!)

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Video unavailable. This content isn't available, try again later. The current session has been " +
                "rate-limited by YouTube for up to an hour. It is recommended to use `-t sleep` to add a delay",
            "Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication",
            "Unable to download API page: HTTP Error 429: Too Many Requests",
        ]
    )
    fun `messages that only a limit gives are recognised`(log: String) =
        assertEquals(Refusal.CERTAIN, refusalIn(log))

    @ParameterizedTest
    @ValueSource(strings = ["Video unavailable", "This video is unavailable", "Video unavailable. This video is not available"])
    fun `a video without a reason may be a limit`(log: String) = assertEquals(Refusal.POSSIBLE, refusalIn(log))

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Private video. Sign in if you've been granted access to this video",
            "Video unavailable. This video has been removed by the uploader",
            "Video unavailable. This video is no longer available because the YouTube account was terminated",
            "Video unavailable. The uploader has not made this video available in your country",
            "Requested format is not available",
            "Unable to download webpage: timed out",
        ]
    )
    fun `what is wrong with one video or the connection is no limit`(log: String) = assertNull(refusalIn(log))
}
