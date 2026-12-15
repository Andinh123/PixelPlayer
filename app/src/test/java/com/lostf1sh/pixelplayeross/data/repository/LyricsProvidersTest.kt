package com.lostf1sh.pixelplayeross.data.repository

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.database.LyricsDao
import com.lostf1sh.pixelplayeross.data.database.LyricsEntity
import com.lostf1sh.pixelplayeross.data.model.LyricsSourcePreference
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.data.network.lyrics.FallbackLyricsSource
import com.lostf1sh.pixelplayeross.data.network.lyrics.LrcLibApiService
import com.lostf1sh.pixelplayeross.data.network.lyrics.LrcLibResponse
import com.lostf1sh.pixelplayeross.data.preferences.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class LyricsProvidersTest {

    private val lrcLib = mockk<LrcLibApiService>()
    private val fallback = mockk<FallbackLyricsSource> {
        coEvery { search(any(), any()) } returns emptyList()
        coEvery { searchPlain(any(), any(), any()) } returns emptyList()
    }
    private val dao = mockk<LyricsDao>(relaxed = true) { coEvery { getLyrics(any()) } returns null }
    private val directory = Files.createTempDirectory("lyrics").toFile()
    private val repository = LyricsRepositoryImpl(
        context = mockk<Context>(relaxed = true) { every { filesDir } returns directory },
        lrcLibApiService = lrcLib,
        lyricsDao = dao,
        okHttpClient = mockk(relaxed = true),
        userPreferencesRepository = mockk<UserPreferencesRepository>(relaxed = true) {
            every { externalLyricsEnabledFlow } returns flowOf(true)
        },
        fallbackLyrics = fallback
    )
    private val song = Song.emptySong().copy(
        id = "7", title = "STORM II (Subtitled)", artist = "GENER8ION, Yung Lean", duration = 173_000L
    )

    private fun found(text: String, name: String = "STORM II", timed: Boolean = true) = LrcLibResponse(
        id = text.hashCode(), name = name, artistName = "GENER8ION", albumName = "", duration = 173.0,
        plainLyrics = text.takeUnless { timed }, syncedLyrics = "[00:01.00]$text".takeIf { timed }
    )

    private fun lrcLibFinds(vararg responses: LrcLibResponse) {
        coEvery { lrcLib.searchLyrics(any(), any(), any(), any()) } returns arrayOf(*responses)
    }

    private suspend fun lyrics() = repository.getLyrics(song, LyricsSourcePreference.API_FIRST, false)

    @Test
    fun `timed lyrics from elsewhere are preferred over untimed ones`() = runTest {
        lrcLibFinds(found("static", timed = false))
        coEvery { fallback.search("STORM II", "GENER8ION") } returns listOf(found("timed"))

        assertThat(lyrics()?.synced?.single()?.line).isEqualTo("timed")
    }

    @Test
    fun `untimed lyrics are kept when nobody has timed ones`() = runTest {
        lrcLibFinds(found("static", timed = false))

        assertThat(lyrics()?.plain).containsExactly("static")
        coVerify(exactly = 0) { fallback.searchPlain(any(), any(), any()) }
    }

    @Test
    fun `lyrics of another song are not taken from any provider`() = runTest {
        lrcLibFinds(found("wrong", name = "Something Else Entirely"))
        coEvery { fallback.search(any(), any()) } returns listOf(found("wrong too", name = "Love and Tears"))

        assertThat(lyrics()).isNull()
    }

    @Test
    fun `a search that only finds other songs doesn't end the rest`() = runTest {
        coEvery { lrcLib.searchLyrics(any(), any(), any(), any()) } returns arrayOf(found("wrong", name = "Other Tune"))
        coEvery { lrcLib.searchLyrics(query = any(), trackName = null, artistName = null, albumName = null) } coAnswers {
            kotlinx.coroutines.delay(50)
            arrayOf(found("right"))
        }

        assertThat(lyrics()?.synced?.single()?.line).isEqualTo("right")
    }

    @Test
    fun `untimed lyrics that were fetched earlier are replaced`() = runTest {
        coEvery { dao.getLyrics(7) } returns LyricsEntity(7, "static", source = "remote")
        coEvery { fallback.search(any(), any()) } returns listOf(found("timed"))

        assertThat(lyrics()?.synced?.single()?.line).isEqualTo("timed")
    }

    @Test
    fun `asking for lyrics looks for timed ones although untimed ones are there`() = runTest {
        coEvery { dao.getLyrics(7) } returns LyricsEntity(7, "mine", source = "manual")
        lrcLibFinds(found("timed"))

        assertThat(repository.fetchFromRemote(song).getOrThrow().first.synced?.single()?.line).isEqualTo("timed")
    }

    @Test
    fun `picking lyrics offers what every provider has`() = runTest {
        lrcLibFinds(found("from lrclib"))
        coEvery { fallback.search(any(), any()) } returns listOf(found("from elsewhere"))

        val offered = repository.searchRemote(song).getOrThrow().second.map { it.lyrics.synced?.single()?.line }

        assertThat(offered).containsExactly("from lrclib", "from elsewhere").inOrder()
    }

    @Test
    fun `asking for lyrics keeps untimed ones when there are no timed ones`() = runTest {
        coEvery { dao.getLyrics(7) } returns LyricsEntity(7, "mine", source = "manual")
        lrcLibFinds(found("other static", timed = false))

        assertThat(repository.fetchFromRemote(song).getOrThrow().second).isEqualTo("mine")
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `untimed lyrics the user chose stay`() = runTest {
        coEvery { dao.getLyrics(7) } returns LyricsEntity(7, "mine", source = "manual")
        coEvery { fallback.search(any(), any()) } returns listOf(found("timed"))

        assertThat(lyrics()?.plain).containsExactly("mine")
        coVerify(exactly = 0) { fallback.search(any(), any()) }
    }
}
