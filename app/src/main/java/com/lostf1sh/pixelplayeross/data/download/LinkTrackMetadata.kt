package com.lostf1sh.pixelplayeross.data.download

import java.util.Locale
import org.json.JSONObject

/** What is known about a downloaded track, ready to be written into its tags. */
data class LinkTrackMetadata(
    val title: String,
    val artist: String,
    val album: String? = null,
    val year: Int? = null,
    val durationMs: Long? = null,
    val sourceUrl: String? = null,
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val artistMbid: String? = null,
) {
    /** Name for the saved file, without its extension. */
    val fileStem: String
        get() = "$artist - $title"
            .replace(FORBIDDEN_FILE_NAME_CHARS, "_")
            .replace(WHITESPACE, " ")
            .take(MAX_STEM_LENGTH)
            .trim(' ', '.')
            .ifBlank { "Track" }

    companion object {
        private const val MAX_STEM_LENGTH = 120
        private const val UNKNOWN_ARTIST = "Unknown Artist"
        private val FORBIDDEN_FILE_NAME_CHARS = Regex("""[\\/:*?"<>|\p{Cc}]""")
        private val WHITESPACE = Regex("""\s+""")
        private val ARTIST_TITLE_SEPARATOR = Regex("""\s+[-–—]\s+""")
        private val CHANNEL_SUFFIX = Regex("""\s+-\s+Topic$|\s*VEVO$""", RegexOption.IGNORE_CASE)

        /**
         * Bracketed remarks about the upload rather than the song, such as "(Official Music Video)"
         * or "[4K]". Remarks that name a different recording ("(Live)", "(Remix)") must survive.
         */
        private val UPLOAD_REMARK = Regex(
            """\s*[(\[【](?:[^()\[\]【】]*\b)?(?:official|lyrics?|visuali[sz]er|audio|video|m/?v|hd|hq|4k|uhd)\b[^()\[\]【】]*[)\]】]""",
            RegexOption.IGNORE_CASE
        )
        private val KEEP_REMARK = Regex(
            """\b(?:live|remix|acoustic|cover|instrumental|karaoke|version|edit|mix|remaster(?:ed)?|demo|feat|ft)\b""",
            RegexOption.IGNORE_CASE
        )

        /** Reads yt-dlp's info JSON. [fallbackUrl] is used when it names no page of its own. */
        fun fromInfoJson(info: JSONObject, fallbackUrl: String): LinkTrackMetadata {
            val rawTitle = info.text("title").orEmpty()
            val uploader = (info.text("channel") ?: info.text("uploader"))
                ?.replace(CHANNEL_SUFFIX, "")
                ?.takeIf { it.isNotBlank() }

            // Music catalogue entries name the track and artist outright. Anything else only has
            // a video title, usually written "Artist - Title (Official Video)".
            val track = info.text("track")
            val creditedArtist = info.textList("artists").joinToString(", ").ifBlank { null } ?: info.text("artist")
            val parsed = splitVideoTitle(cleanVideoTitle(rawTitle))

            return LinkTrackMetadata(
                title = (track ?: parsed.second).ifBlank { rawTitle }.ifBlank { "Track" },
                artist = creditedArtist ?: parsed.first.takeIf { track == null } ?: uploader ?: UNKNOWN_ARTIST,
                album = info.text("album"),
                year = info.optInt("release_year", 0).takeIf { it > 0 }
                    ?: info.text("release_date")?.take(4)?.toIntOrNull(),
                durationMs = info.optDouble("duration", 0.0).takeIf { it > 0.0 }?.let { (it * 1000).toLong() },
                sourceUrl = info.text("webpage_url") ?: fallbackUrl,
            )
        }

        internal fun cleanVideoTitle(title: String): String =
            UPLOAD_REMARK.replace(title) { match -> if (KEEP_REMARK.containsMatchIn(match.value)) match.value else "" }
                .replace(WHITESPACE, " ")
                .trim()

        /** "Artist - Title" as a pair; the artist is null when the title names none. */
        internal fun splitVideoTitle(title: String): Pair<String?, String> {
            val parts = title.split(ARTIST_TITLE_SEPARATOR, limit = 2)
            if (parts.size < 2 || parts.any { it.isBlank() }) return null to title
            // "Artist - Song | Genre | Label": past the first bar is the channel talking.
            val song = parts[1].substringBefore(" | ").trim().removeSurrounding("\"")
            return parts[0].trim() to song.ifBlank { parts[1].trim() }
        }

        private fun JSONObject.text(key: String): String? =
            if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

        private fun JSONObject.textList(key: String): List<String> {
            val array = optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).mapNotNull { array.optString(it).trim().takeIf(String::isNotEmpty) }
        }
    }
}

/** Compares names by their letters and digits only, so punctuation and case don't matter. */
internal fun comparableName(value: String): String =
    value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
