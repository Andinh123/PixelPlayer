package com.lostf1sh.pixelplayeross.data.playlist

import com.lostf1sh.pixelplayeross.data.database.SongSummary
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** A song as a playlist export describes it, which need not be on this device. */
@Serializable
data class ListedSong(
    val title: String,
    val artists: List<String>,
    val album: String = "",
    val durationMs: Long = 0L
)

/** Reads playlist exports in CSV form, such as Exportify's "Track Name, Artist Name(s), ..." files. */
internal object SongListCsv {
    private val TITLE_HEADERS = listOf("track name", "title", "name", "song", "track")
    private val ARTIST_HEADERS = listOf("artist name(s)", "artist name", "artists", "artist")
    private val ALBUM_HEADERS = listOf("album name", "album")
    private val DURATION_HEADERS = listOf("duration (ms)", "track duration (ms)", "duration_ms")

    /** The songs in file order, or null when [text] has no columns for a title and an artist. */
    fun parse(text: String): List<ListedSong>? {
        val rows = rows(text.removePrefix("﻿"))
        val header = rows.firstOrNull()?.map { it.trim().lowercase(Locale.ROOT) } ?: return null
        fun column(names: List<String>) = names.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }
        val title = column(TITLE_HEADERS) ?: return null
        val artist = column(ARTIST_HEADERS) ?: return null
        val album = column(ALBUM_HEADERS)
        val duration = column(DURATION_HEADERS)
        return rows.drop(1).mapNotNull { row ->
            val name = row.getOrNull(title)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            ListedSong(
                title = name,
                // Exportify separates artists with ';' now and with ',' in older files.
                artists = row.getOrNull(artist).orEmpty()
                    .let { it.split(if (';' in it) ';' else ',') }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() },
                album = album?.let(row::getOrNull)?.trim().orEmpty(),
                durationMs = duration?.let(row::getOrNull)?.trim()?.toLongOrNull() ?: 0L
            )
        }
    }

    /** RFC 4180: quoted fields may hold separators, line breaks, and doubled quotes. */
    private fun rows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        fun endRow() {
            row += field.toString()
            field.clear()
            if (row.any { it.isNotBlank() }) rows += row
            row = mutableListOf()
        }
        while (index < text.length) {
            val char = text[index]
            when {
                quoted && char == '"' && text.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                !quoted && char == ',' -> {
                    row += field.toString()
                    field.clear()
                }
                !quoted && char == '\n' -> endRow()
                !quoted && char == '\r' -> Unit
                else -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

/** Finds listed songs in the library. Tags rarely agree letter for letter, so this compares loosely. */
internal class SongListMatcher(summaries: List<SongSummary>) {
    private val byTitle = summaries.groupBy { titleKey(it.title) }
    private val ids = summaries.mapTo(HashSet()) { it.id.toString() }

    /** Whether the library still has the song called [songId]. */
    fun contains(songId: String): Boolean = songId in ids

    /** The id of the library's copy of [song], or null when none is clearly the same recording. */
    fun find(song: ListedSong): String? {
        val wantedArtists = song.artists.map(::key).filter { it.isNotEmpty() }
        return byTitle[titleKey(song.title)].orEmpty()
            .filter { candidate ->
                val artist = key(candidate.artistName)
                wantedArtists.isEmpty() || wantedArtists.any { it in artist || (artist.isNotEmpty() && artist in it) }
            }
            .filter { song.durationMs <= 0L || it.duration <= 0L || difference(song, it) <= MAX_DURATION_DIFFERENCE_MS }
            .minByOrNull { difference(song, it) }
            ?.id?.toString()
    }

    private fun difference(song: ListedSong, candidate: SongSummary) = abs(song.durationMs - candidate.duration)

    companion object {
        /** Keeps a live take or an extended mix from standing in for the studio recording. */
        private const val MAX_DURATION_DIFFERENCE_MS = 12_000L
        private val CREDIT = Regex("""\s*[(\[]\s*(?:feat|ft|with|from)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
        private val TRAILING_CREDIT = Regex("""\s+(?:-\s+from\b|feat\.|ft\.).*$""", RegexOption.IGNORE_CASE)
        private val ACCENTS = Regex("""\p{Mn}+""")

        /** Letters and digits only, without case or accents: "Cô gái" and "Co Gai" are the same. */
        fun key(text: String): String =
            Normalizer.normalize(text.lowercase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD)
                .replace(ACCENTS, "")
                .filter(Char::isLetterOrDigit)

        /** Like [key], leaving out who features on the song and which film it is from. */
        fun titleKey(title: String): String =
            key(title.replace(CREDIT, "").replace(TRAILING_CREDIT, "")).ifEmpty { key(title) }
    }
}

/**
 * Adds [songId] for entry [index] of a list to [current], the playlist as it is now: right after the
 * closest earlier entry that is still in it. Songs the user moved or removed stay where they are.
 */
internal fun insertInListOrder(
    current: List<String>,
    resolvedIds: List<String?>,
    index: Int,
    songId: String
): List<String> {
    if (songId in current) return current
    val position = (index - 1 downTo 0)
        .firstNotNullOfOrNull { earlier -> resolvedIds[earlier]?.let(current::indexOf)?.takeIf { it >= 0 } }
        ?.plus(1)
        ?: 0
    return current.toMutableList().apply { add(position, songId) }
}
