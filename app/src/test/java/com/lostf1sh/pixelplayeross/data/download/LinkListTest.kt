package com.lostf1sh.pixelplayeross.data.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LinkListTest {

    private fun video(id: String) = SharedLink("https://www.youtube.com/watch?v=$id", "youtube:$id")

    @Test
    fun `reads one link per line in order, whatever ends the lines`() {
        val list = LinkList.parse(
            "https://youtu.be/aaaaaaaaaaa\r\n\r\nhttps://youtu.be/bbbbbbbbbbb\n  https://soundcloud.com/a/b  "
        )

        assertEquals(
            listOf(
                video("aaaaaaaaaaa"),
                video("bbbbbbbbbbb"),
                SharedLink("https://soundcloud.com/a/b", "https://soundcloud.com/a/b")
            ),
            list.links
        )
        assertEquals(0, list.unreadableLineCount)
    }

    @Test
    fun `the same video is listed once, however it is spelled`() {
        val list = LinkList.parse(
            "https://youtu.be/aaaaaaaaaaa?si=x\nhttps://music.youtube.com/watch?v=aaaaaaaaaaa&list=RDAMVM"
        )

        assertEquals(listOf(video("aaaaaaaaaaa")), list.links)
    }

    @Test
    fun `playlists and lines without a link are counted, not downloaded`() {
        val list = LinkList.parse(
            "my songs\nhttps://www.youtube.com/playlist?list=PL123\nhttps://youtu.be/aaaaaaaaaaa\nftp://example.com/a"
        )

        assertEquals(LinkList(listOf(video("aaaaaaaaaaa")), playlistCount = 1, unreadableLineCount = 2), list)
    }

    @Test
    fun `several links on one line all count`() {
        assertEquals(
            listOf(video("aaaaaaaaaaa"), video("bbbbbbbbbbb")),
            LinkList.parse("https://youtu.be/aaaaaaaaaaa https://youtu.be/bbbbbbbbbbb").links
        )
    }

    @Test
    fun `an empty file has nothing in it`() {
        assertEquals(LinkList(emptyList(), 0, 0), LinkList.parse("﻿\n \n"))
    }

    @Test
    fun `text saved as UTF-16 is recognised by its byte order mark`() {
        val text = "﻿https://youtu.be/aaaaaaaaaaa\r\n"
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val bytes = text.toByteArray(charset)
            assertEquals(charset, LinkListReader.charsetOf(bytes))
            assertEquals(
                LinkList(listOf(video("aaaaaaaaaaa")), 0, 0),
                LinkList.parse(bytes.toString(LinkListReader.charsetOf(bytes)))
            )
        }
    }

    @Test
    fun `the attempts of a batch sort in list order`() {
        val attempts = (0..1200).map { LinkDownloadRepository.batchAttemptId("batch", it) }
        assertEquals(attempts, attempts.sorted())
        assertTrue(attempts.all { it.startsWith("batch-") })
    }
}
