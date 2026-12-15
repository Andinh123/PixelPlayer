package com.lostf1sh.pixelplayeross.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.lostf1sh.pixelplayeross.data.database.SongOrderEntity
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryStateHolder: LibraryStateHolder,
    private val musicRepository: MusicRepository
) : ViewModel() {

    val songsPagingFlow = libraryStateHolder.songsPagingFlow.cachedIn(viewModelScope)

    val albumsPagingFlow = libraryStateHolder.albumsPagingFlow.cachedIn(viewModelScope)

    val artistsPagingFlow = libraryStateHolder.artistsPagingFlow.cachedIn(viewModelScope)

    val favoritesPagingFlow = libraryStateHolder.favoritesPagingFlow.cachedIn(viewModelScope)

    val favoriteSongCountFlow = libraryStateHolder.favoriteSongCountFlow

    val isLoadingLibrary = libraryStateHolder.isLoadingLibrary

    private val _songQuery = MutableStateFlow<String?>(null)

    /** What the songs are searched for; null while they aren't being searched. */
    val songQuery: StateFlow<String?> = _songQuery.asStateFlow()

    /** The songs that match [songQuery], or null while there is nothing to search for. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val songSearchResults: StateFlow<ImmutableList<Song>?> = _songQuery
        .flatMapLatest { query ->
            if (query.isNullOrBlank()) {
                flowOf(null)
            } else {
                musicRepository.searchSongs(query.trim()).map { it.toImmutableList() }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openSongSearch() {
        _songQuery.value = ""
    }

    fun setSongQuery(query: String) {
        if (_songQuery.value != null) _songQuery.value = query
    }

    fun closeSongSearch() {
        _songQuery.value = null
    }

    private val _isReorderingSongs = MutableStateFlow(false)
    val isReorderingSongs: StateFlow<Boolean> = _isReorderingSongs.asStateFlow()

    /** Keeps moves in the order they were made, and lets cancelling wait for the last of them. */
    private val orderMutex = Mutex()
    private var orderBefore: List<SongOrderEntity> = emptyList()

    fun startReorderingSongs() {
        viewModelScope.launch {
            orderMutex.withLock { orderBefore = musicRepository.getCustomSongPositions() }
            _isReorderingSongs.value = true
        }
    }

    /** Drops a song between two others in the library's custom order. */
    fun moveSong(songId: String, afterId: String?, beforeId: String?): Job = viewModelScope.launch {
        val id = songId.toLongOrNull() ?: return@launch
        orderMutex.withLock {
            musicRepository.moveSongInCustomOrder(id, afterId?.toLongOrNull(), beforeId?.toLongOrNull())
        }
    }

    /** Puts a song at the top or the bottom of the library's custom order. */
    fun moveSongToEdge(songId: String, toTop: Boolean): Job = viewModelScope.launch {
        val id = songId.toLongOrNull() ?: return@launch
        orderMutex.withLock { musicRepository.moveSongToEdgeOfCustomOrder(id, toTop) }
    }

    fun finishReorderingSongs() {
        _isReorderingSongs.value = false
    }

    /** Leaves the songs in the order they had when reordering started. */
    fun cancelReorderingSongs() {
        if (!_isReorderingSongs.value) return
        _isReorderingSongs.value = false
        viewModelScope.launch {
            orderMutex.withLock { musicRepository.restoreCustomSongPositions(orderBefore) }
        }
    }
}
