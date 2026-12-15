package com.lostf1sh.pixelplayeross.presentation.viewmodel

import android.net.Uri
import com.lostf1sh.pixelplayeross.data.download.LinkAudioFormat
import com.lostf1sh.pixelplayeross.data.download.LinkAudioPreset
import com.lostf1sh.pixelplayeross.data.download.LinkAudioQuality
import com.lostf1sh.pixelplayeross.data.download.LinkDownload
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadPreferences
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadRepository
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadStatus
import com.lostf1sh.pixelplayeross.data.download.LinkList
import com.lostf1sh.pixelplayeross.data.download.LinkListReader
import com.lostf1sh.pixelplayeross.data.download.SharedLink
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LinkDownloadsViewModelTest {

    private val preset = LinkAudioPreset(LinkAudioFormat.MP3, LinkAudioQuality.HIGH)
    private val file = mockk<Uri>()
    private val reader = mockk<LinkListReader>()
    private val preferences = mockk<LinkDownloadPreferences> { every { presetFlow } returns flowOf(preset) }
    private val repository = mockk<LinkDownloadRepository>(relaxUnitFun = true) {
        every { observeAll() } returns flowOf(emptyList())
        every { nextTryAt } returns flowOf(null)
        coEvery { find(any()) } returns null
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun link(name: String) = SharedLink("https://example.com/$name", name)

    private fun known(link: SharedLink, status: LinkDownloadStatus, mediaUri: String? = null) {
        coEvery { repository.find(link) } returns LinkDownload(
            sourceKey = link.sourceKey, url = link.url, title = null, artist = null, preset = preset,
            status = status, progressPercent = null, mediaUri = mediaUri, sizeBytes = 0L, errorMessage = null,
            createdAt = 0L
        )
    }

    private fun viewModel() = LinkDownloadsViewModel(repository, preferences, reader)

    @Test
    fun `a file offers only what is neither saved nor on its way`() {
        val (new, saved, running, failed, deleted) = listOf("new", "saved", "running", "failed", "deleted").map(::link)
        val waiting = link("waiting")
        known(waiting, LinkDownloadStatus.WAITING)
        known(saved, LinkDownloadStatus.COMPLETE, mediaUri = "content://media/1")
        known(running, LinkDownloadStatus.QUEUED)
        known(failed, LinkDownloadStatus.FAILED)
        known(deleted, LinkDownloadStatus.COMPLETE, mediaUri = null)
        coEvery { reader.read(file) } returns
            LinkList(listOf(new, saved, running, failed, deleted, waiting), playlistCount = 1, unreadableLineCount = 2)

        val viewModel = viewModel()
        viewModel.openFile(file)

        assertEquals(
            LinkPrompt.Batch(
                links = persistentListOf(new, failed, deleted),
                savedCount = 1,
                runningCount = 2,
                playlistCount = 1,
                unreadableLineCount = 2
            ),
            viewModel.prompt.value
        )
    }

    @Test
    fun `a file that can't be read says so`() {
        coEvery { reader.read(file) } throws IOException("gone")

        val viewModel = viewModel()
        viewModel.openFile(file)

        assertEquals(LinkPrompt.UnreadableFile, viewModel.prompt.value)
    }

    @Test
    fun `the chosen settings apply to every link`() {
        val links = listOf(link("a"), link("b"))
        var queued = false

        viewModel().downloadAll(links) { queued = true }

        coVerify(exactly = 1) { repository.enqueueAll(links, preset) }
        assertEquals(true, queued)
    }
}
