package com.lostf1sh.pixelplayeross.data.download

import androidx.compose.runtime.Immutable
import com.lostf1sh.pixelplayeross.data.model.Song
import com.yausername.youtubedl_android.YoutubeDLException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A video as YouTube's search lists it. */
@Immutable
data class YouTubeVideo(
    val id: String,
    val title: String,
    val channel: String,
    val durationMs: Long,
    val viewCount: Long?
) {
    val link: SharedLink get() = SharedLink(url = "https://www.youtube.com/watch?v=$id", sourceKey = "youtube:$id")
    val thumbnailUrl: String get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"

    /** Something the player can play as it is, with the sound coming from [audioUrl]. */
    fun toSong(audioUrl: String): Song = Song.emptySong().copy(
        id = "external:youtube:$id",
        title = title,
        artist = channel,
        album = "YouTube",
        contentUriString = audioUrl,
        albumArtUriString = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        duration = durationMs
    )
}

/** Why yt-dlp couldn't do what was asked, in the words of the site when it gave a reason. */
class YouTubeException(val reason: String?, cause: Throwable) : IOException(reason, cause)

/** Finds videos on YouTube, and the address their sound can be played from. */
@Singleton
class YouTubeSearch @Inject internal constructor(private val engine: YtDlpEngine) {

    /** Addresses that were looked up before. They work for some hours, and asking again costs a request. */
    private val audioUrls = ConcurrentHashMap<String, String>()

    /** @throws IOException when YouTube can't be reached or doesn't answer. */
    suspend fun search(query: String): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        val answer = ask(
            // The prefix makes this a search whatever the user typed, so it can't be read as an option.
            "ytsearch$RESULTS:$query",
            listOf("--flat-playlist" to null, "--dump-single-json" to null)
        )
        parseResults(answer)
    }

    suspend fun audioUrl(video: YouTubeVideo): String = withContext(Dispatchers.IO) {
        audioUrls[video.id]?.takeIf { isStillGood(it, System.currentTimeMillis()) }?.let { return@withContext it }
        val answer = ask(
            video.link.url,
            listOf(
                "--no-playlist" to null,
                "--format" to "bestaudio[acodec^=opus]/bestaudio/best",
                "--print" to "%(url)s"
            )
        )
        val url = answer.lineSequence().map(String::trim).firstOrNull { it.startsWith("https://") }
            ?: throw IOException("yt-dlp gave no address")
        audioUrls[video.id] = url
        url
    }

    private suspend fun ask(target: String, options: List<Pair<String, String?>>): String = try {
        engine.query(target, options + ("--socket-timeout" to "20"))
    } catch (error: YoutubeDLException) {
        throw YouTubeException(error.message?.let(LinkDownloader::readableYtDlpError), error)
    }

    internal companion object {
        private const val RESULTS = 25
        private val EXPIRY = Regex("""[?&/]expire[=/](\d+)""")
        private val MARGIN_MS = TimeUnit.MINUTES.toMillis(10)

        fun isStillGood(url: String, now: Long): Boolean {
            val expiresAt = EXPIRY.find(url)?.groupValues?.get(1)?.toLongOrNull() ?: return false
            return TimeUnit.SECONDS.toMillis(expiresAt) - MARGIN_MS > now
        }

        fun parseResults(json: String): List<YouTubeVideo> {
            val start = json.indexOf('{').takeIf { it >= 0 } ?: return emptyList()
            val entries = JSONObject(json.substring(start)).optJSONArray("entries") ?: return emptyList()
            return (0 until entries.length()).mapNotNull(entries::optJSONObject).mapNotNull { entry ->
                val id = entry.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
                // Streams that are still running have no length, and can't be downloaded either.
                val seconds = entry.optDouble("duration", 0.0).takeIf { it > 0 } ?: return@mapNotNull null
                YouTubeVideo(
                    id = id,
                    title = entry.optText("title") ?: return@mapNotNull null,
                    channel = entry.optText("channel") ?: entry.optText("uploader").orEmpty(),
                    durationMs = (seconds * 1000).toLong(),
                    viewCount = entry.optLong("view_count", -1L).takeIf { it >= 0 }
                )
            }.distinctBy { it.id }
        }

        private fun JSONObject.optText(name: String): String? =
            if (isNull(name)) null else optString(name).trim().takeIf { it.isNotEmpty() }
    }
}
