package com.lostf1sh.pixelplayeross.presentation.viewmodel

import com.lostf1sh.pixelplayeross.data.download.YouTubeException
import com.lostf1sh.pixelplayeross.data.download.YouTubeSearch
import com.lostf1sh.pixelplayeross.data.download.YouTubeVideo
import com.lostf1sh.pixelplayeross.data.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeSearchViewModelTest {

    private val first = YouTubeVideo("aaaaaaaaaaa", "First", "Channel", 1_000L, null)
    private val second = YouTubeVideo("bbbbbbbbbbb", "Second", "Channel", 1_000L, null)
    private val youTube = mockk<YouTubeSearch> { coEvery { search(any()) } returns listOf(first, second) }
    private val viewModel by lazy { YouTubeSearchViewModel(youTube) }
    private val played = mutableListOf<Song>()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the same search isn't asked again, an empty one not at all`() {
        viewModel.search("  ")
        viewModel.search("song")
        viewModel.search(" song ")

        assertEquals(listOf(first, second), viewModel.uiState.value.videos)
        coVerify(exactly = 1) { youTube.search(any()) }
    }

    @Test
    fun `a search that failed can be tried again`() {
        coEvery { youTube.search(any()) } throws YouTubeException("Too many", IOException())
        viewModel.search("song")
        assertEquals(YouTubeFailure("Too many"), viewModel.uiState.value.failure)

        coEvery { youTube.search(any()) } returns listOf(first)
        viewModel.search("song")
        assertEquals(listOf(first), viewModel.uiState.value.videos)
        assertNull(viewModel.uiState.value.failure)
    }

    @Test
    fun `only the video tapped last is played`() {
        coEvery { youTube.audioUrl(first) } coAnswers { awaitCancellation() }
        coEvery { youTube.audioUrl(second) } returns "https://host/second"

        viewModel.listen(first, played::add)
        assertEquals(first.id, viewModel.uiState.value.loadingId)
        viewModel.listen(second, played::add)

        assertEquals(listOf("https://host/second"), played.map { it.contentUriString })
        assertEquals("external:youtube:${second.id}", played.single().id)
        assertNull(viewModel.uiState.value.loadingId)
    }

    @Test
    fun `results stay when a video can't be played`() {
        viewModel.search("song")
        coEvery { youTube.audioUrl(any()) } throws YouTubeException(null, IOException())
        viewModel.listen(first, played::add)

        assertEquals(emptyList<Song>(), played)
        assertEquals(YouTubeFailure(null), viewModel.uiState.value.failure)
        assertEquals(2, viewModel.uiState.value.videos.size)
    }
}
