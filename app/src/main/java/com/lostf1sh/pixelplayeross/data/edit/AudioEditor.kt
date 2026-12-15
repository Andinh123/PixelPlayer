package com.lostf1sh.pixelplayeross.data.edit

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.lostf1sh.pixelplayeross.data.download.LinkAudioTagger
import com.lostf1sh.pixelplayeross.data.download.LinkMusicLibrary
import com.lostf1sh.pixelplayeross.data.download.LinkTrackMetadata
import com.lostf1sh.pixelplayeross.data.download.YtDlpEngine
import com.lostf1sh.pixelplayeross.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One stretch of a song. An edited song is a row of these, played one after the other. */
data class AudioSegment(val song: Song, val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/** What an edit is encoded as. Edits keep the format of the song they start from where they can. */
internal enum class EditFormat(val extension: String, val sampleRate: Int, val encoder: List<String>) {
    OPUS("opus", 48_000, listOf("-c:a", "libopus", "-b:a", "160k")),
    MP3("mp3", 44_100, listOf("-c:a", "libmp3lame", "-b:a", "320k")),
    AAC("m4a", 44_100, listOf("-c:a", "aac", "-b:a", "256k")),
    FLAC("flac", 44_100, listOf("-c:a", "flac"));

    companion object {
        fun forFile(path: String): EditFormat = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "opus", "ogg", "oga" -> OPUS
            "mp3" -> MP3
            "flac", "wav", "aif", "aiff" -> FLAC
            else -> AAC
        }
    }
}

/** Cuts and joins songs with the FFmpeg that ships for yt-dlp. The originals are never changed. */
@Singleton
internal class AudioEditor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: YtDlpEngine,
    private val library: LinkMusicLibrary
) {
    /** Saves [segments] as a new song called [title] and returns its MediaStore uri. */
    suspend fun save(segments: List<AudioSegment>, title: String, onProgress: (Float) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            require(segments.isNotEmpty() && segments.all { it.durationMs > 0L })
            val first = segments.first().song
            val format = EditFormat.forFile(first.path)
            val workDir = File(context.cacheDir, "audio_edit/${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val output = File(workDir, "edit.${format.extension}")
                val totalMs = segments.sumOf { it.durationMs }
                engine.runFfmpeg(ffmpegArguments(segments, format, output)) { positionMs ->
                    onProgress((positionMs.toFloat() / totalMs).coerceIn(0f, 1f))
                }
                val metadata = LinkTrackMetadata(
                    title = title,
                    artist = first.artist,
                    album = first.album,
                    year = first.year.takeIf { it > 0 }
                )
                LinkAudioTagger.write(output, metadata, embeddedCover(first))
                library.add(output, metadata.fileStem)
            } finally {
                workDir.deleteRecursively()
            }
        }

    private fun embeddedCover(song: Song): ByteArray? = runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(song.path)
            retriever.embeddedPicture
        }
    }.getOrNull()

    companion object {
        internal fun ffmpegArguments(
            segments: List<AudioSegment>,
            format: EditFormat,
            output: File
        ): List<String> = buildList {
            segments.forEach { segment ->
                addAll(listOf("-ss", seconds(segment.startMs), "-t", seconds(segment.durationMs), "-i", segment.song.path))
            }
            // Joined songs may differ in rate and channels, which concat can't take as they are.
            val layout = "aformat=sample_rates=${format.sampleRate}:channel_layouts=stereo"
            val inputs = segments.indices.joinToString("") { "[$it:a:0]$layout[a$it];" }
            val labels = segments.indices.joinToString("") { "[a$it]" }
            add("-filter_complex")
            add("$inputs${labels}concat=n=${segments.size}:v=0:a=1[out]")
            addAll(listOf("-map", "[out]", "-map_metadata", "-1"))
            addAll(format.encoder)
            add(output.path)
        }

        private fun seconds(ms: Long): String = String.format(Locale.ROOT, "%d.%03d", ms / 1000, ms % 1000)
    }
}
