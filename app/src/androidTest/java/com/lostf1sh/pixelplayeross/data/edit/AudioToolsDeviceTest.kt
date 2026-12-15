package com.lostf1sh.pixelplayeross.data.edit

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.download.LinkAudioFormat
import com.lostf1sh.pixelplayeross.data.download.LinkAudioPreset
import com.lostf1sh.pixelplayeross.data.download.LinkAudioQuality
import com.lostf1sh.pixelplayeross.data.download.LinkMusicLibrary
import com.lostf1sh.pixelplayeross.data.download.SharedLink
import com.lostf1sh.pixelplayeross.data.download.YtDlpEngine
import com.lostf1sh.pixelplayeross.data.model.Song
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the bundled FFmpeg and yt-dlp for real. The download test needs a network connection. */
@RunWith(AndroidJUnit4::class)
class AudioToolsDeviceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val engine = YtDlpEngine(context)
    private val library = LinkMusicLibrary(context)
    private val editor = AudioEditor(context, engine, library)
    private val workDir = File(context.cacheDir, "audio_tools_test").apply { mkdirs() }
    private val saved = mutableListOf<Uri>()

    @After
    fun cleanUp() {
        saved.forEach(library::remove)
        workDir.deleteRecursively()
    }

    private fun tone(extension: String, vararg encoder: String, seconds: Int = 10): Song = runBlocking {
        val file = File(workDir, "tone$seconds.$extension")
        engine.runFfmpeg(
            listOf("-f", "lavfi", "-i", "sine=frequency=440:duration=$seconds", *encoder, file.path)
        ) {}
        Song.emptySong().copy(
            id = "1", title = "Tone", artist = "Tester", album = "Tests", path = file.path, duration = seconds * 1000L
        )
    }

    private fun check(uri: Uri, expectedMs: Long, mimeType: String) {
        saved += uri
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, uri)
            assertThat(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)).isEqualTo("Tone (edit)")
            assertThat(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)).isEqualTo("Tester")
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertThat(duration).isIn(com.google.common.collect.Range.closed(expectedMs - 150, expectedMs + 150))
        }
        val extractor = MediaExtractor().apply { setDataSource(context, uri, null) }
        assertThat(extractor.getTrackFormat(0).getString(MediaFormat.KEY_MIME)).isEqualTo(mimeType)
        extractor.release()
    }

    @Test
    fun trimCutAndMergeInEveryFormat() = runBlocking {
        val formats = listOf(
            tone("mp3", "-c:a", "libmp3lame") to "audio/mpeg",
            tone("opus", "-c:a", "libopus") to "audio/opus",
            tone("m4a", "-c:a", "aac") to "audio/mp4a-latm",
            tone("flac", "-c:a", "flac") to "audio/raw" // Android decodes FLAC while extracting it
        )
        for ((song, mimeType) in formats) {
            check(editor.save(listOf(AudioSegment(song, 2_000L, 5_500L)), "Tone (edit)") {}, 3_500L, mimeType)
            val cut = listOf(AudioSegment(song, 0L, 2_000L), AudioSegment(song, 6_000L, 10_000L))
            check(editor.save(cut, "Tone (edit)") {}, 6_000L, mimeType)
        }
        val mixed = formats.map { (song, _) -> AudioSegment(song, 0L, song.duration) }
        var progress = 0f
        check(editor.save(mixed, "Tone (edit)") { progress = it }, 40_000L, "audio/mpeg")
        assertThat(progress).isGreaterThan(0f)
    }

    @Test
    fun everyFormatDownloadsAtItsChosenQuality() = runBlocking {
        val link = SharedLink.parse("https://youtu.be/jNQXAC9IVRw")!!
        val expected = mapOf(
            LinkAudioFormat.OPUS to "audio/opus",
            LinkAudioFormat.AAC to "audio/mp4a-latm",
            LinkAudioFormat.MP3 to "audio/mpeg"
        )
        for ((format, mimeType) in expected) {
            val sizes = listOf(LinkAudioQuality.HIGH, LinkAudioQuality.LOW).map { quality ->
                val fetched = engine.fetchAudio(link, LinkAudioPreset(format, quality), File(workDir, "fetch")) {}
                val extractor = MediaExtractor().apply { setDataSource(fetched.audio.path) }
                assertThat(extractor.getTrackFormat(0).getString(MediaFormat.KEY_MIME)).isEqualTo(mimeType)
                extractor.release()
                fetched.audio.length()
            }
            // Proof that the stream was encoded anew instead of copied at whatever rate it had.
            assertThat(sizes[1]).isLessThan(sizes[0] * 3 / 4)
        }
    }
}
