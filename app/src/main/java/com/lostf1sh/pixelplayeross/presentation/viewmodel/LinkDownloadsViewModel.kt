package com.lostf1sh.pixelplayeross.presentation.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lostf1sh.pixelplayeross.data.download.LinkAudioPreset
import com.lostf1sh.pixelplayeross.data.download.LinkDownload
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadPreferences
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadRepository
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadStatus
import com.lostf1sh.pixelplayeross.data.download.LinkList
import com.lostf1sh.pixelplayeross.data.download.LinkListReader
import com.lostf1sh.pixelplayeross.data.download.SharedLink
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

@Immutable
data class LinkDownloadsUiState(
    val active: ImmutableList<LinkDownload> = persistentListOf(),
    val waiting: ImmutableList<LinkDownload> = persistentListOf(),
    val failed: ImmutableList<LinkDownload> = persistentListOf(),
    val completed: ImmutableList<LinkDownload> = persistentListOf()
) {
    val isEmpty: Boolean get() = active.isEmpty() && waiting.isEmpty() && failed.isEmpty() && completed.isEmpty()
}

internal fun List<LinkDownload>.toLinkDownloadsUiState() = LinkDownloadsUiState(
    active = filter { it.status.isActive }.toImmutableList(),
    waiting = filter { it.status == LinkDownloadStatus.WAITING }.toImmutableList(),
    failed = filter { it.status == LinkDownloadStatus.FAILED }.toImmutableList(),
    completed = filter { it.status == LinkDownloadStatus.COMPLETE }.toImmutableList()
)

/** What the download sheet shows for the text it was given. */
sealed interface LinkPrompt {
    data object Checking : LinkPrompt
    data object NoLink : LinkPrompt
    data object Playlist : LinkPrompt

    /** @property existing an earlier download of the same link, finished or still running. */
    @Immutable
    data class Ready(val link: SharedLink, val existing: LinkDownload?) : LinkPrompt

    /** The file that was opened can't be read as text. */
    data object UnreadableFile : LinkPrompt

    /**
     * A file with many links.
     *
     * @property links the ones to fetch, which leaves out what is saved or on its way already.
     */
    @Immutable
    data class Batch(
        val links: ImmutableList<SharedLink>,
        val savedCount: Int,
        val runningCount: Int,
        val playlistCount: Int,
        val unreadableLineCount: Int
    ) : LinkPrompt
}

@HiltViewModel
class LinkDownloadsViewModel @Inject constructor(
    private val repository: LinkDownloadRepository,
    private val preferences: LinkDownloadPreferences,
    private val linkListReader: LinkListReader
) : ViewModel() {

    val uiState: StateFlow<LinkDownloadsUiState> = repository.observeAll()
        .map(List<LinkDownload>::toLinkDownloadsUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LinkDownloadsUiState())

    /** When a song waiting for YouTube's limit to pass is tried next. */
    val nextTryAt: StateFlow<Long?> = repository.nextTryAt
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val preset: StateFlow<LinkAudioPreset> = preferences.presetFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, LinkAudioPreset())

    private val _prompt = MutableStateFlow<LinkPrompt?>(null)
    val prompt: StateFlow<LinkPrompt?> = _prompt.asStateFlow()
    private var promptJob: Job? = null

    /** Opens the download sheet for [text], a link or a share message containing one. */
    fun openPrompt(text: String?) {
        promptJob?.cancel()
        val link = SharedLink.parse(text)
        _prompt.value = when {
            link == null -> LinkPrompt.NoLink
            link.isPlaylist -> LinkPrompt.Playlist
            else -> LinkPrompt.Checking
        }
        if (link == null || link.isPlaylist) return
        promptJob = viewModelScope.launch {
            _prompt.value = LinkPrompt.Ready(link, repository.find(link))
        }
    }

    /** Opens the download sheet for a text file with a link on each line. */
    fun openFile(uri: Uri) {
        promptJob?.cancel()
        _prompt.value = LinkPrompt.Checking
        promptJob = viewModelScope.launch {
            _prompt.value = try {
                batchPrompt(linkListReader.read(uri))
            } catch (error: IOException) {
                Timber.tag("LinkDownloadsViewModel").w(error, "Could not read a list of links")
                LinkPrompt.UnreadableFile
            }
        }
    }

    private suspend fun batchPrompt(list: LinkList): LinkPrompt {
        val existing = list.links.associateWith { repository.find(it) }
        val (running, idle) = list.links.partition {
            val status = existing[it]?.status
            status?.isActive == true || status == LinkDownloadStatus.WAITING
        }
        val (saved, wanted) = idle.partition { existing[it]?.mediaUri != null }
        return LinkPrompt.Batch(
            links = wanted.toImmutableList(),
            savedCount = saved.size,
            runningCount = running.size,
            playlistCount = list.playlistCount,
            unreadableLineCount = list.unreadableLineCount
        )
    }

    fun dismissPrompt() {
        promptJob?.cancel()
        _prompt.value = null
    }

    fun setPreset(preset: LinkAudioPreset) {
        viewModelScope.launch { preferences.setPreset(preset) }
    }

    /** [onQueued] runs once the download is safely on the list, so the caller may then close. */
    fun download(link: SharedLink, onQueued: () -> Unit = {}) {
        viewModelScope.launch {
            repository.enqueue(link, preset.value)
            onQueued()
        }
    }

    /** Like [download], for a whole list: every link gets the preset chosen now. */
    fun downloadAll(links: List<SharedLink>, onQueued: () -> Unit = {}) {
        viewModelScope.launch {
            repository.enqueueAll(links, preset.value)
            onQueued()
        }
    }

    fun retry(download: LinkDownload) {
        viewModelScope.launch { repository.retry(download) }
    }

    fun retryAll(downloads: List<LinkDownload>) {
        viewModelScope.launch { repository.retryAll(downloads) }
    }

    fun tryWaitingNow() {
        viewModelScope.launch { repository.tryWaitingNow() }
    }

    fun forget(download: LinkDownload) {
        viewModelScope.launch { repository.forget(download) }
    }
}
