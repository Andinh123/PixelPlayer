package com.lostf1sh.pixelplayeross.presentation.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lostf1sh.pixelplayeross.data.download.YouTubeException
import com.lostf1sh.pixelplayeross.data.download.YouTubeSearch
import com.lostf1sh.pixelplayeross.data.download.YouTubeVideo
import com.lostf1sh.pixelplayeross.data.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * @property query what [videos] were searched for; null before the first search.
 * @property loadingId the video that was tapped, while the address of its sound is looked up.
 * @property failure set when the last search or tap didn't work.
 */
@Immutable
data class YouTubeSearchUiState(
    val query: String? = null,
    val videos: ImmutableList<YouTubeVideo> = persistentListOf(),
    val isSearching: Boolean = false,
    val loadingId: String? = null,
    val failure: YouTubeFailure? = null
)

/** @property reason what YouTube said, if anything. */
@Immutable
data class YouTubeFailure(val reason: String?)

@HiltViewModel
class YouTubeSearchViewModel @Inject constructor(private val youTube: YouTubeSearch) : ViewModel() {

    private val _uiState = MutableStateFlow(YouTubeSearchUiState())
    val uiState: StateFlow<YouTubeSearchUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null
    private var listenJob: Job? = null

    fun search(query: String) {
        val wanted = query.trim()
        if (wanted.isEmpty()) return
        val current = _uiState.value
        if (current.query == wanted && (current.isSearching || current.videos.isNotEmpty())) return
        searchJob?.cancel()
        listenJob?.cancel()
        _uiState.value = YouTubeSearchUiState(query = wanted, isSearching = true)
        searchJob = viewModelScope.launch {
            val failure = attempt {
                val videos = youTube.search(wanted).toImmutableList()
                _uiState.update { it.copy(videos = videos) }
            }
            _uiState.update { it.copy(isSearching = false, failure = failure) }
        }
    }

    /** Gets [video] ready for listening; tapping another one meanwhile takes its place. */
    fun listen(video: YouTubeVideo, play: (Song) -> Unit) {
        listenJob?.cancel()
        _uiState.update { it.copy(loadingId = video.id, failure = null) }
        listenJob = viewModelScope.launch {
            val failure = attempt { play(video.toSong(youTube.audioUrl(video))) }
            _uiState.update { it.copy(loadingId = null, failure = failure) }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): YouTubeFailure? = try {
        block()
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: IOException) {
        Timber.tag("YouTubeSearchViewModel").w(error, "YouTube didn't answer")
        YouTubeFailure((error as? YouTubeException)?.reason)
    }
}
