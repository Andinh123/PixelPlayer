package com.lostf1sh.pixelplayeross.data.artwork

import com.lostf1sh.pixelplayeross.data.model.Song
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/** An album cover from an online catalogue: a small version to choose by, and the one to keep. */
data class CoverOption(val thumbnailUrl: String, val imageUrl: String, val album: String, val artist: String) {

    /** The album's own name. iTunes adds what kind of release it is, as in "Homewrecker - Single". */
    val albumName: String get() = album.replace(RELEASE_KIND, "").trim()

    private companion object {
        val RELEASE_KIND = Regex("""\s+-\s+(?:Single|EP)$""", RegexOption.IGNORE_CASE)
    }
}

/** Looks for album covers in the public catalogues of Deezer and iTunes, which need no account. */
class CoverSearch @Inject constructor(private val client: OkHttpClient) {

    /** @throws IOException when neither catalogue can be reached. */
    suspend fun search(query: String): List<CoverOption> = withContext(Dispatchers.IO) {
        val sources = listOf<Pair<HttpUrl, (JSONObject) -> List<CoverOption>>>(
            DEEZER.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("limit", "$RESULTS_PER_SOURCE")
                .build() to ::parseDeezer,
            ITUNES.toHttpUrl().newBuilder()
                .addQueryParameter("term", query)
                .addQueryParameter("media", "music")
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", "$RESULTS_PER_SOURCE")
                .build() to ::parseItunes
        )
        val results = coroutineScope {
            sources.map { (url, parse) ->
                async {
                    try {
                        parse(JSONObject(fetch(url.toString()).decodeToString()))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("CoverSearch").w(error, "No covers from ${url.host}")
                        null
                    }
                }
            }.awaitAll()
        }
        if (results.all { it == null }) throw IOException("No cover catalogue could be reached")
        alternate(results.filterNotNull()).distinctBy { it.imageUrl }
    }

    suspend fun download(option: CoverOption): ByteArray =
        withContext(Dispatchers.IO) { fetch(option.imageUrl) }

    private fun fetch(url: String): ByteArray =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} from ${response.request.url.host}")
            response.body.bytes()
        }

    internal companion object {
        private const val DEEZER = "https://api.deezer.com/search"
        private const val ITUNES = "https://itunes.apple.com/search"
        private const val RESULTS_PER_SOURCE = 25
        private val BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")

        /** What to search for at first: the main artist and the name, without "(Lyric Video)" and the like. */
        fun queryFor(artist: String, name: String): String {
            val mainArtist = artist.split(',', ';').first().trim()
                .takeUnless { it.contains("unknown artist", ignoreCase = true) || it == "<unknown>" }
            val plainName = name.replace(BRACKETS, "").trim().ifEmpty { name.trim() }
            return listOfNotNull(mainArtist, plainName).filter { it.isNotEmpty() }.joinToString(" ")
        }

        /**
         * The album all of [songs] are on, or null when they aren't on one. Without an album tag Android
         * names the folder a file is in, which says nothing about songs that merely lie there together.
         */
        fun commonAlbum(songs: List<Song>): String? {
            val album = songs.firstOrNull()?.album?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (songs.any { it.album.trim() != album }) return null
            if (album.equals("Unknown Album", ignoreCase = true) || album == "<unknown>") return null
            return album.takeUnless { songs.all { song -> File(song.path).parentFile?.name == album } }
        }

        fun parseDeezer(json: JSONObject): List<CoverOption> = json.optJSONArray("data").objects().mapNotNull { track ->
            val album = track.optJSONObject("album") ?: return@mapNotNull null
            CoverOption(
                thumbnailUrl = album.optString("cover_medium"),
                imageUrl = album.optString("cover_xl"),
                album = album.optString("title"),
                artist = track.optJSONObject("artist")?.optString("name").orEmpty()
                // An album without a cover has an address with the picture's id left out.
            ).takeIf { it.imageUrl.startsWith("https://") && "/cover//" !in it.imageUrl }
        }

        /** iTunes only lists small sizes, but serves the same address at any size that is asked for. */
        fun parseItunes(json: JSONObject): List<CoverOption> = json.optJSONArray("results").objects().mapNotNull { track ->
            val small = track.optString("artworkUrl100")
            if (!small.startsWith("https://") || "100x100bb" !in small) return@mapNotNull null
            CoverOption(
                thumbnailUrl = small.replace("100x100bb", "300x300bb"),
                imageUrl = small.replace("100x100bb", "1000x1000bb"),
                album = track.optString("collectionName"),
                artist = track.optString("artistName")
            )
        }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

        /** The best of each list first, as each is in order of relevance. */
        fun <T> alternate(lists: List<List<T>>): List<T> =
            (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
    }
}
