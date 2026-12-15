package com.lostf1sh.pixelplayeross.data.download

import com.lostf1sh.pixelplayeross.data.musicbrainz.MusicBrainzApiService
import com.lostf1sh.pixelplayeross.data.musicbrainz.MusicBrainzMatch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/** Fills in what a video page doesn't say about a track, when MusicBrainz clearly knows it. */
@Singleton
internal class MusicBrainzTagMatcher @Inject constructor(
    private val api: MusicBrainzApiService
) {
    suspend fun enrich(metadata: LinkTrackMetadata): LinkTrackMetadata {
        val matches = try {
            api.searchRecording(
                title = metadata.title,
                artist = metadata.artist,
                album = metadata.album,
                durationMs = metadata.durationMs
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("MusicBrainzTagMatcher").w(error, "Lookup failed, keeping the site's own tags")
            return metadata
        }
        val match = matches.firstOrNull { isSameRecording(metadata, it) } ?: return metadata
        return metadata.copy(
            album = metadata.album ?: match.album.takeIf { it.isNotBlank() },
            year = metadata.year ?: match.year.takeIf { it > 0 },
            recordingMbid = match.recordingId,
            releaseMbid = match.releaseId,
            artistMbid = match.artistId
        )
    }

    companion object {
        private const val MIN_SCORE = 90

        /** Videos often carry a short intro or outro around the recording itself. */
        private const val MAX_DURATION_DIFFERENCE_MS = 10_000L

        /**
         * Nobody reviews an automatic match, so it has to be certain: the same title, the same
         * artist (or the first of several credited ones), and about the same length.
         */
        internal fun isSameRecording(metadata: LinkTrackMetadata, match: MusicBrainzMatch): Boolean {
            if (match.score < MIN_SCORE) return false
            if (comparableName(match.title) != comparableName(metadata.title)) return false
            val wanted = comparableName(metadata.artist)
            val found = comparableName(match.artist)
            if (wanted.isEmpty() || found.isEmpty()) return false
            if (!wanted.startsWith(found) && !found.startsWith(wanted)) return false
            val expected = metadata.durationMs
            val actual = match.durationMs
            return expected == null || actual == null || abs(expected - actual) <= MAX_DURATION_DIFFERENCE_MS
        }
    }
}
