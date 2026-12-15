package com.lostf1sh.pixelplayeross.data.playlist

import com.lostf1sh.pixelplayeross.data.database.SongSummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SongListTest {

    private fun library(vararg songs: SongSummary) = SongListMatcher(songs.toList())
    private fun song(id: Long, title: String, artist: String, duration: Long = 200_000L) =
        SongSummary(id, title, artist, "Album", duration)

    @Test
    fun `an Exportify file is read in order, quotes and byte order mark included`() {
        val csv = "\uFEFFTrack URI,ISRC,Track Name,Album Name,Artist Name(s),Release Date,Duration (ms)\r\n" +
            "uri:1,X,\"Wish - From \"\"Snow, White\"\"\",\"Film\",\"Rachel;Disney\",2025,291586\r\n" +
            "uri:2,Y,\"cô gái\",\"yesteryear\",\"Phùng\",2020,202941\r\n"

        assertEquals(
            listOf(
                ListedSong("Wish - From \"Snow, White\"", listOf("Rachel", "Disney"), "Film", 291_586L),
                ListedSong("cô gái", listOf("Phùng"), "yesteryear", 202_941L)
            ),
            SongListCsv.parse(csv)
        )
    }

    @Test
    fun `a file without title and artist columns is not a song list`() {
        assertNull(SongListCsv.parse("#EXTM3U\n#EXTINF:1,a\n/music/a.mp3"))
        assertNull(SongListCsv.parse(""))
    }

    @Test
    fun `songs match despite accents, case, features and film credits`() {
        val matcher = library(
            song(1, "Co Gai Nhan Ai", "Phung Khanh Linh"),
            song(2, "Wish", "Rachel Zegler, Disney"),
            song(3, "Song", "A feat. B")
        )

        assertEquals("1", matcher.find(ListedSong("cô gái nhân ái", listOf("Phùng Khánh Linh"))))
        assertEquals("2", matcher.find(ListedSong("Wish - From \"Film\"", listOf("Rachel Zegler", "Disney"))))
        assertEquals("3", matcher.find(ListedSong("Song (feat. B)", listOf("A", "B"))))
    }

    @Test
    fun `another artist or a much longer version is not a match`() {
        val matcher = library(song(1, "Hello", "Someone"), song(2, "Hello", "Adele", duration = 400_000L))

        assertNull(matcher.find(ListedSong("Hello", listOf("Adele"), durationMs = 295_000L)))
    }

    @Test
    fun `a song found later takes its place after the closest earlier one`() {
        val resolved = listOf("a", null, "c", null)

        assertEquals(listOf("a", "b", "c"), insertInListOrder(listOf("a", "c"), resolved, 1, "b"))
        assertEquals(listOf("c", "d", "x"), insertInListOrder(listOf("c", "x"), resolved, 3, "d"))
        assertEquals(listOf("b", "x"), insertInListOrder(listOf("x"), resolved, 1, "b"))
        assertEquals(listOf("b", "a"), insertInListOrder(listOf("b", "a"), resolved, 1, "b"))
    }
}
