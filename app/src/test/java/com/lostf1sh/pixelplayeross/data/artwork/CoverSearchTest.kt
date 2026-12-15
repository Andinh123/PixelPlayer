package com.lostf1sh.pixelplayeross.data.artwork

import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.model.Song
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test

class CoverSearchTest {

    private fun search(answers: Map<String, String>) = CoverSearch(
        OkHttpClient.Builder().addInterceptor { chain ->
            val answer = answers[chain.request().url.host]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("")
                .code(if (answer == null) 503 else 200).body(answer.orEmpty().toResponseBody()).build()
        }.build()
    )

    private val deezer = """{"data": [
        {"artist": {"name": "A"}, "album": {"title": "One", "cover_medium": "https://d/one/250", "cover_xl": "https://d/one/1000"}},
        {"artist": {"name": "A"}, "album": {"title": "One", "cover_medium": "https://d/one/250", "cover_xl": "https://d/one/1000"}},
        {"artist": {"name": "A"}, "album": {"title": "Bare", "cover_medium": "https://d/images/cover//250", "cover_xl": "https://d/images/cover//1000"}}
    ]}"""
    private val itunes = """{"results": [
        {"artistName": "B", "collectionName": "Two", "artworkUrl100": "https://i/two/100x100bb.jpg"}
    ]}"""

    @Test
    fun `covers of both catalogues are listed once each`() = runTest {
        val covers = search(mapOf("api.deezer.com" to deezer, "itunes.apple.com" to itunes)).search("x")

        assertThat(covers).containsExactly(
            CoverOption("https://d/one/250", "https://d/one/1000", "One", "A"),
            CoverOption("https://i/two/300x300bb.jpg", "https://i/two/1000x1000bb.jpg", "Two", "B")
        ).inOrder()
    }

    @Test
    fun `one catalogue is enough, none is an error`() = runTest {
        assertThat(search(mapOf("itunes.apple.com" to itunes)).search("x")).hasSize(1)
        assertThat(runCatching { search(emptyMap()).search("x") }.exceptionOrNull())
            .isInstanceOf(IOException::class.java)
    }

    @Test
    fun `the album's name comes without the kind of release`() {
        fun named(album: String) = CoverOption("", "", album, "").albumName

        assertThat(named("Homewrecker - Single")).isEqualTo("Homewrecker")
        assertThat(named("Sports car (remixes) - EP")).isEqualTo("Sports car (remixes)")
        assertThat(named("OK Computer")).isEqualTo("OK Computer")
        assertThat(named("Single")).isEqualTo("Single")
    }

    @Test
    fun `songs are only of one album when a tag says so`() {
        fun song(album: String, path: String) = Song.emptySong().copy(album = album, path = path)

        assertThat(CoverSearch.commonAlbum(listOf(song("A", "/m/x/1"), song("A", "/m/y/2")))).isEqualTo("A")
        assertThat(CoverSearch.commonAlbum(listOf(song("A", "/m/x/1"), song("B", "/m/x/2")))).isNull()
        assertThat(CoverSearch.commonAlbum(listOf(song("Unknown Album", "/m/x/1")))).isNull()
        // Downloads without an album tag, which Android files under the name of their folder.
        assertThat(
            CoverSearch.commonAlbum(
                listOf(song("PixelPlayer", "/Music/PixelPlayer/1.opus"), song("PixelPlayer", "/Music/PixelPlayer/2.opus"))
            )
        ).isNull()
    }

    @Test
    fun `the first search leaves out what isn't part of the name`() {
        assertThat(CoverSearch.queryFor("GENER8ION, Yung Lean", "STORM II (Subtitled)")).isEqualTo("GENER8ION STORM II")
        assertThat(CoverSearch.queryFor("Unknown Artist", "Track [Lyric Video]")).isEqualTo("Track")
        assertThat(CoverSearch.queryFor("Sigur Rós", "( )")).isEqualTo("Sigur Rós ( )")
    }
}
