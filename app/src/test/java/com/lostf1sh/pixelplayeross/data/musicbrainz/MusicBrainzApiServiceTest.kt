package com.lostf1sh.pixelplayeross.data.musicbrainz

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.jupiter.api.Test

class MusicBrainzApiServiceTest {
    /** Answers with [codes] in turn, then keeps repeating the last one. */
    private class FakeServer(private vararg val codes: Int) {
        var requests = 0
        val service = MusicBrainzApiService(
            OkHttpClient.Builder().addInterceptor { chain ->
                val code = codes[requests++.coerceAtMost(codes.lastIndex)]
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                    .header("Retry-After", "1")
                    .body("""{"recordings": [{"id": "found", "title": "Track"}]}""".toResponseBody())
                    .build()
            }.build()
        )
    }

    @Test
    fun `a busy server is asked again`() = runTest {
        val server = FakeServer(503, 503, 200)

        val found = server.service.searchRecording("Track", "Artist", null, null)

        assertThat(found.single().recordingId).isEqualTo("found")
        assertThat(server.requests).isEqualTo(3)
    }

    @Test
    fun `it gives up on a server that stays busy`() = runTest {
        val server = FakeServer(503)
        val error = runCatching { server.service.searchRecording("Track", "Artist", null, null) }.exceptionOrNull()

        assertThat(error).isInstanceOf(MusicBrainzBusyException::class.java)
        assertThat(server.requests).isEqualTo(6)
    }

    @Test
    fun `other errors are not retried`() = runTest {
        val server = FakeServer(400)
        val error = runCatching { server.service.searchRecording("Track", "Artist", null, null) }.exceptionOrNull()

        assertThat(error).hasMessageThat().contains("400")
        assertThat(server.requests).isEqualTo(1)
    }

    @Test
    fun `recording query escapes lucene syntax`() {
        val query = MusicBrainzApiService.buildRecordingQuery(
            title = "Love (Live): Part II",
            artist = "AC/DC",
            album = "Hits + More"
        )

        assertThat(query).contains("recording:\"Love \\(Live\\)\\: Part II\"")
        assertThat(query).contains("artist:\"AC\\/DC\"")
        assertThat(query).contains("release:\"Hits \\+ More\"")
    }

    @Test
    fun `parser returns canonical ids and prioritizes matching official release`() {
        val response = JSONObject(
            """
            {
              "recordings": [{
                "id": "recording-id",
                "score": 82,
                "title": "Track Name",
                "length": 201000,
                "first-release-date": "2020-04-03",
                "artist-credit": [{
                  "name": "Main Artist",
                  "artist": {"id": "artist-id", "name": "Main Artist"}
                }],
                "releases": [
                  {"id": "bootleg-id", "title": "Other Album", "status": "Bootleg"},
                  {"id": "release-id", "title": "Target Album", "status": "Official", "date": "2020-04-03"}
                ]
              }]
            }
            """.trimIndent()
        )

        val result = MusicBrainzApiService.parseSearchResponse(
            json = response,
            expectedTitle = "Track Name",
            expectedArtist = "Main Artist",
            expectedAlbum = "Target Album",
            expectedDurationMs = 200500
        ).single()

        assertThat(result.recordingId).isEqualTo("recording-id")
        assertThat(result.releaseId).isEqualTo("release-id")
        assertThat(result.artistId).isEqualTo("artist-id")
        assertThat(result.year).isEqualTo(2020)
        assertThat(result.score).isEqualTo(100)
    }

    @Test
    fun `duration mismatch lowers otherwise similar result`() {
        val response = JSONObject(
            """
            {"recordings": [{
              "id": "recording-id",
              "score": 75,
              "title": "Track",
              "length": 280000,
              "artist-credit": [{"name": "Artist", "artist": {"id": "artist-id"}}]
            }]}
            """.trimIndent()
        )

        val result = MusicBrainzApiService.parseSearchResponse(
            json = response,
            expectedTitle = "Track",
            expectedArtist = "Artist",
            expectedAlbum = null,
            expectedDurationMs = 180000
        ).single()

        assertThat(result.score).isEqualTo(79)
    }
}
