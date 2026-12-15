package com.lostf1sh.pixelplayeross.presentation.viewmodel

import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lostf1sh.pixelplayeross.data.artwork.CoverOption
import com.lostf1sh.pixelplayeross.data.artwork.CoverSearch
import com.lostf1sh.pixelplayeross.data.media.CoverArtUpdate
import com.lostf1sh.pixelplayeross.presentation.components.CoverArtCropResult
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** @property fetching the cover that was tapped, while its full size is on the way. */
@Immutable
data class CoverSearchUiState(
    val covers: ImmutableList<CoverOption> = persistentListOf(),
    val isSearching: Boolean = false,
    val failed: Boolean = false,
    val fetching: CoverOption? = null
)

@HiltViewModel
class CoverSearchViewModel @Inject constructor(private val coverSearch: CoverSearch) : ViewModel() {

    private val _uiState = MutableStateFlow(CoverSearchUiState())
    val uiState: StateFlow<CoverSearchUiState> = _uiState.asStateFlow()
    private var job: Job? = null

    fun search(query: String) {
        job?.cancel()
        if (query.isBlank()) return
        _uiState.value = CoverSearchUiState(isSearching = true)
        job = viewModelScope.launch {
            _uiState.value = try {
                CoverSearchUiState(covers = coverSearch.search(query.trim()).toImmutableList())
            } catch (error: IOException) {
                Timber.tag(TAG).w(error, "Cover search failed")
                CoverSearchUiState(failed = true)
            }
        }
    }

    fun pick(option: CoverOption, onPicked: (CoverArtCropResult) -> Unit) {
        job?.cancel()
        _uiState.update { it.copy(fetching = option, failed = false) }
        job = viewModelScope.launch {
            val cover = try {
                val bytes = coverSearch.download(option)
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    ?.let { CoverArtCropResult(it.asImageBitmap(), CoverArtUpdate(bytes, "image/jpeg")) }
            } catch (error: IOException) {
                Timber.tag(TAG).w(error, "Could not fetch a cover")
                null
            }
            _uiState.update { it.copy(fetching = null, failed = cover == null) }
            if (cover != null) onPicked(cover)
        }
    }

    /** Forgets everything, so that the next song doesn't start with the covers of this one. */
    fun close() {
        job?.cancel()
        _uiState.value = CoverSearchUiState()
    }

    private companion object {
        const val TAG = "CoverSearchViewModel"
    }
}
