package com.lostf1sh.pixelplayeross.presentation.viewmodel

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.media.SongMetadataEditor
import com.lostf1sh.pixelplayeross.data.model.Lyrics
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.data.model.SyncedLine
import com.lostf1sh.pixelplayeross.data.preferences.UserPreferencesRepository
import com.lostf1sh.pixelplayeross.data.repository.MusicRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsStateHolderTest {

    @Test
    fun withPersistedLyrics_replacesAlbumArtUriWhenMetadataWriteRefreshesArtworkPath() {
        val originalSong = testSong(albumArtUriString = "file:///cache/song_art_1_old.jpg")

        val updatedSong = originalSong.withPersistedLyrics(
            rawLyrics = "New lyrics",
            refreshedAlbumArtUri = "file:///cache/song_art_1_new.jpg"
        )

        assertThat(updatedSong.lyrics).isEqualTo("New lyrics")
        assertThat(updatedSong.albumArtUriString).isEqualTo("file:///cache/song_art_1_new.jpg")
    }

    @Test
    fun withPersistedLyrics_keepsExistingAlbumArtUriWhenMetadataWriteDoesNotReturnOne() {
        val originalSong = testSong(albumArtUriString = "content://art/song_art_1.jpg")

        val updatedSong = originalSong.withPersistedLyrics(
            rawLyrics = "Imported lyrics",
            refreshedAlbumArtUri = null
        )

        assertThat(updatedSong.lyrics).isEqualTo("Imported lyrics")
        assertThat(updatedSong.albumArtUriString).isEqualTo("content://art/song_art_1.jpg")
    }

    private val stored = Lyrics(plain = listOf("Stored"), areFromRemote = false)
    private val storedTimed = stored.copy(synced = listOf(SyncedLine(1_000, "Stored")))

    private fun search(
        stored: Pair<Lyrics, String>?,
        online: Result<Pair<Lyrics, String>>,
        check: suspend (MusicRepository, LyricsStateHolder, List<String>) -> Unit
    ) = runTest {
        val messages = mutableListOf<String>()
        val musicRepository = mockk<MusicRepository>(relaxed = true) {
            coEvery { getStoredLyrics(any()) } returns stored
            coEvery { getLyricsFromRemote(any()) } returns online
            coEvery { searchRemoteLyrics(any()) } returns Result.success("query" to emptyList())
        }
        val holder = LyricsStateHolder(
            musicRepository = musicRepository,
            userPreferencesRepository = mockk(relaxed = true),
            songMetadataEditor = mockk<SongMetadataEditor>(relaxed = true)
        )
        holder.initialize(backgroundScope, RecordingLyricsLoadCallback(), MutableStateFlow(StablePlayerState()))
        holder.searchUiState.test {
            assertThat(awaitItem()).isEqualTo(LyricsSearchUiState.Idle)
            holder.fetchLyricsForSong(testSong(albumArtUriString = null), forcePickResults = false) {
                "message".also(messages::add)
            }
            assertThat(awaitItem()).isEqualTo(LyricsSearchUiState.Loading)
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        testScheduler.advanceUntilIdle()
        check(musicRepository, holder, messages)
    }

    @Test
    fun searchingWithTimedLyrics_stillSearches_andLetsTheUserPick() =
        search(storedTimed to "[00:01.00]Stored", Result.failure(IllegalStateException())) { repository, holder, _ ->
            assertThat(holder.searchUiState.value).isInstanceOf(LyricsSearchUiState.PickResult::class.java)
            coVerify(exactly = 1) { repository.searchRemoteLyrics(any()) }
        }

    @Test
    fun searchingWithUntimedLyrics_takesTheTimedOnesThatAreFound() {
        val timed = Lyrics(synced = listOf(SyncedLine(1_000, "Online")), areFromRemote = true)
        search(stored to "Stored", Result.success(timed to "[00:01.00]Online")) { _, holder, _ ->
            assertThat(holder.searchUiState.value).isEqualTo(LyricsSearchUiState.Success(timed))
        }
    }

    @Test
    fun searchingWithUntimedLyrics_saysWhenThereAreNoTimedOnes() =
        search(stored to "Stored", Result.success(stored to "Stored")) { _, holder, messages ->
            assertThat(holder.searchUiState.value).isEqualTo(LyricsSearchUiState.Success(stored))
            assertThat(messages).hasSize(1)
        }

    private fun testSong(albumArtUriString: String?): Song {
        return Song(
            id = "1",
            title = "Indian Summer",
            artist = "Blood Cultures",
            album = "Happy Birthday",
            path = "/music/indian-summer.mp3",
            contentUriString = "content://media/external/audio/media/1",
            albumArtUriString = albumArtUriString,
            duration = 295_000L,
            mimeType = "audio/mpeg",
            bitrate = 320_000,
            sampleRate = 44_100,
            artistId = 1L,
            albumId = 1L
        )
    }

    private class RecordingLyricsLoadCallback : LyricsLoadCallback {
        override fun onLoadingStarted(songId: String) = Unit

        override fun onLyricsLoaded(songId: String, lyrics: Lyrics?) = Unit
    }
}
