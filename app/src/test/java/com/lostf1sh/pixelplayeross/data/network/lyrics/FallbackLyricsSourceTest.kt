package com.lostf1sh.pixelplayeross.data.network.lyrics

import com.google.common.truth.Truth.assertThat
import java.util.Base64
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test

class FallbackLyricsSourceTest {

    @Test
    fun `credits and the title line are left out, sung lines with a colon are not`() {
        assertThat(
            FallbackLyricsSource.withoutCredits(
                "[ti:Song]\r\n[ar:Singer]\r\n[00:00.00]Song - Singer\r\n[00:00.10]Lyrics by：Someone\r\n" +
                    "[00:01.00] 作词 : 某人\r\n[00:05.00]First line\r\n\r\n[00:09.00]She said: hello"
            )
        ).isEqualTo("[00:05.00]First line\n[00:09.00]She said: hello")
    }

    @Test
    fun `an instrumental has no lyrics`() {
        assertThat(FallbackLyricsSource.withoutCredits("[00:01.58]纯音乐，请欣赏")).isEmpty()
    }

    @Test
    fun `both providers answer in LRCLIB's form`() = runTest {
        val lrc = Base64.getEncoder().encodeToString("[00:01.00]From KuGou".toByteArray())
        val source = FallbackLyricsSource(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url
                val answer = when {
                    url.encodedPath == "/api/search/get" -> """{"result": {"songs": [{"id": 5, "name": "Song",
                        "duration": 180000, "artists": [{"name": "A"}, {"name": "B"}], "album": {"name": "Album"}}]}}"""
                    url.encodedPath == "/api/song/lyric" -> """{"lrc": {"lyric": "[00:01.00]From NetEase"}}"""
                    url.encodedPath == "/api/v3/search/song" ->
                        """{"data": {"info": [{"hash": "h", "songname": "Song", "singername": "A、B", "duration": 181}]}}"""
                    url.encodedPath == "/search" -> """{"candidates": [{"id": "1", "accesskey": "k"}]}"""
                    else -> """{"content": "$lrc"}"""
                }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("").code(200)
                    .body(answer.toResponseBody()).build()
            }.build()
        )

        val found = source.search("Song", "A")

        assertThat(found.map { it.syncedLyrics })
            .containsExactly("[00:01.00]From NetEase", "[00:01.00]From KuGou").inOrder()
        assertThat(found.map { it.artistName }.toSet()).containsExactly("A, B")
        assertThat(found.map { it.duration }).containsExactly(180.0, 181.0).inOrder()
        assertThat(found.all { it.id < 0 }).isTrue()
    }
}
