package com.lostf1sh.pixelplayeross.data.download

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * A web link to fetch audio from.
 *
 * @property url what yt-dlp is given. Always http(s), so it can never be read as an option.
 * @property sourceKey identity used to recognise a link that was downloaded before. The different
 * spellings of one YouTube video (youtu.be, /shorts/, music.youtube.com, tracking parameters)
 * share a key.
 */
data class SharedLink(val url: String, val sourceKey: String, val isPlaylist: Boolean = false) {

    companion object {
        private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
        private val VIDEO_ID_REGEX = Regex("""[A-Za-z0-9_-]{11}""")
        private val VIDEO_PATHS = setOf("shorts", "live", "embed", "v")
        private const val TRAILING_PUNCTUATION = ".,;:!?)]}"

        /** The first web link in [text], which may be a whole share message around it. */
        fun parse(text: String?): SharedLink? = URL_REGEX.find(text.orEmpty())?.value?.let(::fromUrl)

        /** Every usable web link in [text], in order. */
        fun parseAll(text: String): List<SharedLink> =
            URL_REGEX.findAll(text).mapNotNull { fromUrl(it.value) }.toList()

        private fun fromUrl(url: String): SharedLink? {
            val raw = url.trimEnd { it in TRAILING_PUNCTUATION }
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            // Credentials in a link have no place in a command line or in the file's tags.
            if (uri.rawUserInfo != null) return null

            if (!isYouTubeHost(host)) return SharedLink(url = raw, sourceKey = raw.substringBefore('#'))

            val videoId = youTubeVideoId(host, uri)
            if (videoId != null) {
                return SharedLink(
                    url = "https://www.youtube.com/watch?v=$videoId",
                    sourceKey = "youtube:$videoId",
                )
            }
            return SharedLink(
                url = raw,
                sourceKey = raw.substringBefore('#'),
                isPlaylist = uri.path.orEmpty().startsWith("/playlist"),
            )
        }

        private fun isYouTubeHost(host: String): Boolean =
            host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")

        private fun youTubeVideoId(host: String, uri: URI): String? {
            val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            val candidate = when {
                host == "youtu.be" -> segments.firstOrNull()
                segments.firstOrNull() == "watch" -> queryParameter(uri, "v")
                segments.firstOrNull() in VIDEO_PATHS -> segments.getOrNull(1)
                else -> null
            }
            return candidate?.takeIf { VIDEO_ID_REGEX.matches(it) }
        }

        private fun queryParameter(uri: URI, name: String): String? =
            uri.rawQuery.orEmpty().split('&')
                .firstOrNull { it.substringBefore('=') == name }
                ?.substringAfter('=', "")
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
    }
}
