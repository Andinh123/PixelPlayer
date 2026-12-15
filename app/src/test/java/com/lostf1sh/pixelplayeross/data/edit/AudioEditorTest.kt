package com.lostf1sh.pixelplayeross.data.edit

import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.presentation.screens.preciseTime
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditMode
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditorUiState
import com.lostf1sh.pixelplayeross.presentation.viewmodel.segments
import java.io.File
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AudioEditorTest {

    private val song = Song(
        id = "1", title = "Song", artist = "Artist", artistId = 1L, album = "Album", albumId = 1L,
        path = "/music/song.mp3", contentUriString = "content://1", albumArtUriString = null,
        duration = 100_000L, mimeType = "audio/mpeg", bitrate = null, sampleRate = null
    )

    private fun ranges(state: AudioEditorUiState) = segments(state).map { it.startMs to it.endMs }

    @Test
    fun `trim keeps the selection and cut keeps the rest`() {
        val state = AudioEditorUiState(song = song, startMs = 10_000L, endMs = 30_000L)

        assertEquals(listOf(10_000L to 30_000L), ranges(state))
        assertEquals(listOf(0L to 10_000L, 30_000L to 100_000L), ranges(state.copy(mode = AudioEditMode.CUT)))
    }

    @Test
    fun `edits that change nothing or leave nothing can't be saved`() {
        val whole = AudioEditorUiState(song = song, startMs = 0L, endMs = 100_000L)

        assertTrue(ranges(whole).isEmpty())
        assertTrue(ranges(whole.copy(mode = AudioEditMode.CUT)).isEmpty())
        assertTrue(ranges(whole.copy(mode = AudioEditMode.MERGE, mergeSongs = persistentListOf(song))).isEmpty())
    }

    @Test
    fun `ffmpeg gets one input per segment and joins them in order`() {
        val arguments = AudioEditor.ffmpegArguments(
            listOf(AudioSegment(song, 0L, 10_050L), AudioSegment(song, 30_000L, 100_000L)),
            EditFormat.MP3,
            File("out.mp3")
        )

        assertEquals(listOf("-ss", "0.000", "-t", "10.050", "-i", "/music/song.mp3"), arguments.take(6))
        assertTrue(arguments[arguments.indexOf("-filter_complex") + 1].endsWith("[a0][a1]concat=n=2:v=0:a=1[out]"))
        assertEquals("out.mp3", arguments.last())
    }

    @Test
    fun `an edit keeps the format of its song`() {
        assertEquals(EditFormat.MP3, EditFormat.forFile("/a/b.MP3"))
        assertEquals(EditFormat.OPUS, EditFormat.forFile("/a/b.opus"))
        assertEquals(EditFormat.FLAC, EditFormat.forFile("/a/b.wav"))
        assertEquals(EditFormat.AAC, EditFormat.forFile("/a/b.m4a"))
        assertEquals("3:07.5", preciseTime(187_540L))
    }
}
