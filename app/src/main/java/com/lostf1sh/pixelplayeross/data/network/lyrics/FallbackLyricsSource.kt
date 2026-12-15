package com.lostf1sh.pixelplayeross.data.network.lyrics

import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber

/**
 * Where to look for lyrics LRCLIB doesn't have, or only has untimed: NetEase Cloud Music and KuGou,
 * whose lyrics are mostly timed, and then lyrics.ovh, which has plain text from several sites.
 *
 * Results take LRCLIB's form, so they are checked against the song in the same way. None of these
 * promises anything about its interface, so whatever goes wrong here counts as "nothing found".
 */
class FallbackLyricsSource @Inject constructor(private val client: OkHttpClient) {

    /** Lyrics of songs that sound like the one asked for; the caller has to check which are it. */
    suspend fun search(title: String, artist: String): List<LrcLibResponse> = withContext(Dispatchers.IO) {
        coroutineScope {
            listOf(
                async { orEmpty("NetEase") { searchNetEase(title, artist) } },
                async { orEmpty("KuGou") { searchKuGou(title, artist) } }
            ).awaitAll().flatten()
        }
    }

    /** Plain text only. The site doesn't say how long its song is, so it is given [durationSeconds]. */
    suspend fun searchPlain(title: String, artist: String, durationSeconds: Double): List<LrcLibResponse> =
        withContext(Dispatchers.IO) { orEmpty("lyrics.ovh") { searchLyricsOvh(title, artist, durationSeconds) } }

    private suspend fun searchNetEase(title: String, artist: String): List<LrcLibResponse> = coroutineScope {
        val url = "$NETEASE/search/get".toHttpUrl().newBuilder()
            .addQueryParameter("s", "$artist $title".trim())
            .addQueryParameter("type", "1")
            .addQueryParameter("limit", "$NETEASE_RESULTS")
            .build()
        parseNetEaseSongs(JSONObject(fetch(url.toString()))).map { song ->
            async {
                orEmpty("NetEase") {
                    val lyrics = fetch("$NETEASE/song/lyric?lv=1&kv=1&tv=-1&id=${song.id}")
                    listOfNotNull(song.withLyrics(JSONObject(lyrics).optJSONObject("lrc")?.optString("lyric")))
                }
            }
        }.awaitAll().flatten()
    }

    private suspend fun searchKuGou(title: String, artist: String): List<LrcLibResponse> = coroutineScope {
        val query = "$artist $title".trim()
        val url = KUGOU_SONGS.toHttpUrl().newBuilder().addQueryParameter("keyword", query).build()
        parseKuGouSongs(JSONObject(fetch(url.toString()))).map { song ->
            async {
                orEmpty("KuGou") {
                    val candidatesUrl = KUGOU_LYRICS.toHttpUrl().newBuilder()
                        .addQueryParameter("keyword", query)
                        .addQueryParameter("duration", "${song.durationMs}")
                        .addQueryParameter("hash", song.id)
                        .build()
                    val candidate = JSONObject(fetch(candidatesUrl.toString()))
                        .optJSONArray("candidates")?.optJSONObject(0) ?: return@orEmpty emptyList()
                    val downloadUrl = KUGOU_DOWNLOAD.toHttpUrl().newBuilder()
                        .addQueryParameter("id", candidate.optString("id"))
                        .addQueryParameter("accesskey", candidate.optString("accesskey"))
                        .build()
                    val content = JSONObject(fetch(downloadUrl.toString())).optString("content")
                    listOfNotNull(song.withLyrics(Base64.getDecoder().decode(content).decodeToString()))
                }
            }
        }.awaitAll().flatten()
    }

    private fun searchLyricsOvh(title: String, artist: String, durationSeconds: Double): List<LrcLibResponse> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        val url = LYRICS_OVH.toHttpUrl().newBuilder().addPathSegment(artist).addPathSegment(title).build()
        val text = JSONObject(fetch(url.toString())).optString("lyrics").replace("\r\n", "\n").trim()
        if (text.isEmpty()) return emptyList()
        return listOf(
            LrcLibResponse(
                id = -1,
                name = title,
                artistName = artist,
                albumName = "",
                duration = durationSeconds,
                plainLyrics = text,
                syncedLyrics = null
            )
        )
    }

    private inline fun orEmpty(source: String, block: () -> List<LrcLibResponse>): List<LrcLibResponse> = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("FallbackLyricsSource").d("Nothing from $source: ${error.message}")
        emptyList()
    }

    private fun fetch(url: String): String {
        val request = Request.Builder().url(url).header("Referer", "https://music.163.com").build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
    }

    internal data class FoundSong(
        val id: String,
        val title: String,
        val artists: String,
        val album: String,
        val durationMs: Long
    ) {
        fun withLyrics(raw: String?): LrcLibResponse? {
            val lyrics = withoutCredits(raw.orEmpty())
            if (lyrics.isEmpty()) return null
            val isTimed = TIMED_LINE.containsMatchIn(lyrics)
            return LrcLibResponse(
                // Below zero, where LRCLIB's own numbers never are.
                id = -1 - (id.hashCode() and 0x3FFFFFFF),
                name = title,
                artistName = artists,
                albumName = album,
                duration = durationMs / 1000.0,
                plainLyrics = lyrics.takeUnless { isTimed },
                syncedLyrics = lyrics.takeIf { isTimed }
            )
        }
    }

    internal companion object {
        private const val NETEASE = "https://music.163.com/api"
        private const val NETEASE_RESULTS = 5
        private const val KUGOU_SONGS =
            "https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&showtype=0&pagesize=5"
        private const val KUGOU_LYRICS = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc"
        private const val KUGOU_DOWNLOAD = "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8"
        private const val LYRICS_OVH = "https://api.lyrics.ovh/v1"
        private val TIMED_LINE = Regex("""^\[\d+:\d+""", RegexOption.MULTILINE)
        private val TIME_TAGS = Regex("""^(?:\[[^\]]*])+""")

        private val TITLE_TAG = Regex("""\[ti:([^\]]*)]""")

        /** "作词 : Name", "Lyrics by：Name" and so on, which come before the first line that is sung. */
        private val CREDIT = Regex("""^(?:[\u4E00-\u9FFF/\s]{2,16}|[A-Za-z &/]{2,40} by)\s*[:：].*""")
        private const val INSTRUMENTAL_NOTICE = "纯音乐"

        fun parseNetEaseSongs(json: JSONObject): List<FoundSong> {
            val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
            return (0 until songs.length()).mapNotNull(songs::optJSONObject).map { song ->
                val artists = song.optJSONArray("artists")
                FoundSong(
                    id = song.optString("id"),
                    title = song.optString("name"),
                    artists = (0 until (artists?.length() ?: 0))
                        .mapNotNull { artists?.optJSONObject(it)?.optString("name") }
                        .joinToString(", "),
                    album = song.optJSONObject("album")?.optString("name").orEmpty(),
                    durationMs = song.optLong("duration")
                )
            }
        }

        fun parseKuGouSongs(json: JSONObject): List<FoundSong> {
            val songs = json.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
            return (0 until songs.length()).mapNotNull(songs::optJSONObject).map { song ->
                FoundSong(
                    id = song.optString("hash"),
                    title = song.optString("songname"),
                    artists = song.optString("singername").replace("、", ", "),
                    album = song.optString("album_name"),
                    durationMs = song.optLong("duration") * 1_000L
                )
            }
        }

        /** The lines that are sung; empty when there are none, as for an instrumental. */
        fun withoutCredits(raw: String): String {
            if (INSTRUMENTAL_NOTICE in raw) return ""
            val title = TITLE_TAG.find(raw)?.groupValues?.get(1)?.trim().orEmpty()
            return raw.removePrefix("\uFEFF").lines()
                .filter { it.isNotBlank() }
                .dropWhile { line ->
                    val text = line.trim().replace(TIME_TAGS, "").trim()
                    // KuGou starts with a line of its own: "Title - Artist".
                    text.isEmpty() || CREDIT.matches(text) || (title.isNotEmpty() && text.startsWith("$title - "))
                }
                .joinToString("\n")
                .trim()
        }
    }
}
