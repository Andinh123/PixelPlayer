package com.lostf1sh.pixelplayeross.utils

import android.net.Uri

object LocalArtworkUri {
    const val SCHEME = "pixelplayer_local_art"
    private val LEGACY_SCHEME = charArrayOf(
        'p', 'i', 'x', 'e', 'l', 'p', 'l', 'a', 'y', '_',
        'l', 'o', 'c', 'a', 'l', '_', 'a', 'r', 't'
    ).concatToString()
    private const val HOST_SONG = "song"
    private const val CACHE_BUST_QUERY = "t"

    fun buildSongUri(songId: Long): String = "$SCHEME://$HOST_SONG/$songId"
    fun buildSongUriWithTimestamp(songId: Long): String = buildSongUri(songId) + "?t=${System.currentTimeMillis()}"

    /**
     * The address for the cover of a song that a scan came across again. Pictures are kept in memory
     * by address, so a file that was changed needs a new one for its new cover to be seen, and one
     * that wasn't keeps the address it has.
     */
    fun afterRescan(songId: Long, storedUri: String?, isFileChanged: Boolean, dateModified: Long): String = when {
        isFileChanged -> buildSongUri(songId) + "?t=$dateModified"
        storedUri != null && parseSongId(storedUri) == songId -> storedUri
        else -> buildSongUri(songId)
    }

    fun isLocalArtworkUri(uriString: String?): Boolean {
        return uriString?.let { it.startsWith("$SCHEME://") || it.startsWith("$LEGACY_SCHEME://") } == true
    }

    fun isLocalArtworkUri(uri: Uri?): Boolean {
        return uri?.toString()?.let(::isLocalArtworkUri) == true
    }

    fun parseSongId(uriString: String): Long? {
        if (!isLocalArtworkUri(uriString)) return null
        val scheme = if (uriString.startsWith("$SCHEME://")) SCHEME else LEGACY_SCHEME
        val prefix = "$scheme://$HOST_SONG/"
        return uriString.removePrefix(prefix)
            .substringBefore('?')
            .toLongOrNull()
    }

    fun looksLikeVolatileArtworkUri(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val normalized = uriString.lowercase()
        val isLegacyCachedFileUri = normalized.contains("song_art_") &&
            (
                normalized.startsWith("content://") ||
                    normalized.startsWith("file://") ||
                    normalized.startsWith("/") ||
                    normalized.contains(".provider/")
                )
        val isSharedArtworkUri = normalized.startsWith("content://") &&
            normalized.contains(".artwork/song/")
        return isLegacyCachedFileUri || isSharedArtworkUri
    }

    fun parseSongIdFromVolatileArtworkUri(uriString: String?): Long? {
        if (uriString.isNullOrBlank()) return null
        if (!looksLikeVolatileArtworkUri(uriString)) return null

        val normalized = uriString.lowercase()
        if (normalized.startsWith("content://") && normalized.contains(".artwork/song/")) {
            return normalized
                .substringAfter(".artwork/song/")
                .substringBefore('?')
                .substringBefore('/')
                .toLongOrNull()
        }

        val fileName = uriString.substringAfterLast('/').substringBefore('?')
        if (!fileName.startsWith("song_art_")) {
            return null
        }

        return fileName
            .removePrefix("song_art_")
            .substringBefore('_')
            .substringBefore('.')
            .toLongOrNull()
    }

    fun extractCacheBustToken(uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        val query = uriString.substringAfter('?', "")
        if (query.isBlank()) return null
        return query
            .split('&')
            .asSequence()
            .mapNotNull { entry ->
                val separatorIndex = entry.indexOf('=')
                if (separatorIndex <= 0) return@mapNotNull null
                val key = entry.substring(0, separatorIndex)
                if (key != CACHE_BUST_QUERY) return@mapNotNull null
                entry.substring(separatorIndex + 1).takeIf { it.isNotBlank() }
            }
            .firstOrNull()
    }

    fun resolveSongArtworkUri(
        storedUri: String?,
        songId: Long
    ): String? {
        val normalizedStoredUri = storedUri?.takeIf { it.isNotBlank() } ?: return null

        return when {
            isLocalArtworkUri(normalizedStoredUri) -> {
                if (normalizedStoredUri.contains("?t=")) {
                    normalizedStoredUri
                } else {
                    buildSongUri(songId)
                }
            }
            looksLikeVolatileArtworkUri(normalizedStoredUri) -> buildSongUri(songId)
            else -> normalizedStoredUri
        }
    }
}
