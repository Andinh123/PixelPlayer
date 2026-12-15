package com.lostf1sh.pixelplayeross.data.download

import com.lostf1sh.pixelplayeross.data.musicbrainz.MusicBrainzMatch
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class LinkTrackMetadataTest {

    private fun metadata(json: String) = LinkTrackMetadata.fromInfoJson(JSONObject(json), "https://fallback.test")

    @Test
    fun `catalogue entries use the credited track, artists and album`() {
        val result = metadata(
            """{"title":"Song","track":"Song","artists":["First","Second"],"artist":"First, Second",
               "album":"Record","release_year":2019,"duration":201.5,"channel":"First - Topic",
               "webpage_url":"https://www.youtube.com/watch?v=abc"}"""
        )

        assertEquals("Song", result.title)
        assertEquals("First, Second", result.artist)
        assertEquals("Record", result.album)
        assertEquals(2019, result.year)
        assertEquals(201_500L, result.durationMs)
        assertEquals("https://www.youtube.com/watch?v=abc", result.sourceUrl)
    }

    @Test
    fun `a video title is split into artist and title without upload remarks`() {
        val result = metadata("""{"title":"The Band - A Song (Official Music Video) [4K]","channel":"TheBandVEVO"}""")

        assertEquals("The Band", result.artist)
        assertEquals("A Song", result.title)
        assertNull(result.album)
        assertEquals("https://fallback.test", result.sourceUrl)
    }

    @Test
    fun `a title without an artist falls back to the channel`() {
        val result = metadata("""{"title":"Just A Title","channel":"Someone - Topic","album":null}""")

        assertEquals("Someone", result.artist)
        assertEquals("Just A Title", result.title)
        assertNull(result.album)
    }

    @Test
    fun `missing information still gives a usable name`() {
        val result = metadata("{}")

        assertEquals("Unknown Artist - Track", result.fileStem)
    }

    @ParameterizedTest
    @CsvSource(
        "A - B (Official Video),A - B",
        "A - B [Official Lyric Video],A - B",
        "A - B (Lyrics),A - B",
        "A - B (Official Live Video),A - B (Official Live Video)",
        "A - B (Audio Remix),A - B (Audio Remix)",
        "A - B (feat. C),A - B (feat. C)",
        "A - B (Summer),A - B (Summer)",
        "A - B (Videotape),A - B (Videotape)",
    )
    fun `only remarks about the upload are removed`(title: String, expected: String) {
        assertEquals(expected, LinkTrackMetadata.cleanVideoTitle(title))
    }

    @Test
    fun `file names hold nothing a file system refuses`() {
        assertEquals("AC_DC - What_ _Live_", LinkTrackMetadata(title = "What? \"Live\"", artist = "AC/DC").fileStem)
        assertTrue(LinkTrackMetadata(title = "x".repeat(500), artist = "y").fileStem.length <= 120)
    }

    @Test
    fun `tags carry the title, artist and source`() {
        val tags = LinkAudioTagger.tagsOf(
            LinkTrackMetadata(title = "Song", artist = "Band", sourceUrl = "https://example.test/1")
        )

        assertArrayEquals(arrayOf("Song"), tags["TITLE"])
        assertArrayEquals(arrayOf("Band"), tags["ARTIST"])
        assertArrayEquals(arrayOf("Song"), tags["ALBUM"])
        assertArrayEquals(arrayOf("https://example.test/1"), tags["SOURCE"])
        assertFalse("DATE" in tags)
    }

    @Test
    fun `MusicBrainz is only believed when title, artist and length agree`() {
        val track = LinkTrackMetadata(title = "Don't Stop", artist = "The Band", durationMs = 200_000L)
        val match = MusicBrainzMatch(
            recordingId = "id", releaseId = null, artistId = null, title = "Don’t Stop", artist = "The Band",
            album = "Record", year = 2000, durationMs = 203_000L, score = 100, disambiguation = null
        )

        assertTrue(MusicBrainzTagMatcher.isSameRecording(track, match))
        assertTrue(MusicBrainzTagMatcher.isSameRecording(track, match.copy(artist = "The Band feat. Guest")))
        assertFalse(MusicBrainzTagMatcher.isSameRecording(track, match.copy(title = "Don’t Stop (live)")))
        assertFalse(MusicBrainzTagMatcher.isSameRecording(track, match.copy(artist = "Another Band")))
        assertFalse(MusicBrainzTagMatcher.isSameRecording(track, match.copy(durationMs = 240_000L)))
        assertFalse(MusicBrainzTagMatcher.isSameRecording(track, match.copy(score = 60)))
    }
}
