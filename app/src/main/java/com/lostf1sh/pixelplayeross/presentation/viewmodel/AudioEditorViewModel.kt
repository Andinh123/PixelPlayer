package com.lostf1sh.pixelplayeross.presentation.viewmodel

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.edit.AudioEditor
import com.lostf1sh.pixelplayeross.data.edit.AudioSegment
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

enum class AudioEditMode {
    /** Keep only the selection. */
    TRIM,

    /** Remove the selection and join what is left. */
    CUT,

    /** Join whole songs. */
    MERGE
}

@Immutable
data class AudioEditorUiState(
    val song: Song? = null,
    val mode: AudioEditMode = AudioEditMode.TRIM,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val mergeSongs: ImmutableList<Song> = persistentListOf(),
    val title: String = "",
    val isPreviewing: Boolean = false,
    /** 0 to 1 while saving, null otherwise. */
    val savingProgress: Float? = null,
    val savedUri: Uri? = null,
    val error: String? = null
) {
    val durationMs: Long get() = song?.duration ?: 0L
    val canSave: Boolean get() = savingProgress == null && title.isNotBlank() && segments(this).isNotEmpty()
}

/** The stretches an edit plays, or none when it would leave nothing or change nothing. */
internal fun segments(state: AudioEditorUiState): List<AudioSegment> {
    val song = state.song ?: return emptyList()
    val end = song.duration
    val wholeSong = state.startMs <= 0L && state.endMs >= end
    return when (state.mode) {
        AudioEditMode.TRIM ->
            if (wholeSong) emptyList() else listOf(AudioSegment(song, state.startMs, state.endMs))
        AudioEditMode.CUT -> listOf(
            AudioSegment(song, 0L, state.startMs),
            AudioSegment(song, state.endMs, end)
        )
        AudioEditMode.MERGE ->
            if (state.mergeSongs.size < 2) emptyList() else state.mergeSongs.map { AudioSegment(it, 0L, it.duration) }
    }.filter { it.durationMs >= MIN_SEGMENT_MS }
}

internal const val MIN_SEGMENT_MS = 100L

@HiltViewModel
class AudioEditorViewModel @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val editor: AudioEditor
) : ViewModel() {
    private val _uiState = MutableStateFlow(AudioEditorUiState())
    val uiState: StateFlow<AudioEditorUiState> = _uiState.asStateFlow()
    private var saveJob: Job? = null

    /** Plays the edit before it exists. It takes audio focus, so the app's own playback pauses. */
    private val previewPlayer by lazy {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        val active = player.playWhenReady &&
                            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY)
                        _uiState.update { it.copy(isPreviewing = active) }
                    }
                })
            }
    }
    private var previewPrepared = false

    fun load(songId: String) {
        if (_uiState.value.song != null) return
        viewModelScope.launch {
            val song = musicRepository.getSong(songId).first()
            if (song == null || song.path.isBlank() || song.duration <= 0L) {
                _uiState.update { it.copy(error = context.getString(R.string.audio_editor_unavailable)) }
                return@launch
            }
            _uiState.update {
                it.copy(
                    song = song,
                    endMs = song.duration,
                    mergeSongs = persistentListOf(song),
                    title = context.getString(R.string.audio_editor_default_title, song.title)
                )
            }
        }
    }

    fun setMode(mode: AudioEditMode) = edit { it.copy(mode = mode) }

    fun setTitle(title: String) = _uiState.update { it.copy(title = title) }

    fun setSelection(startMs: Long, endMs: Long) = edit { state ->
        val start = startMs.coerceIn(0L, (state.durationMs - MIN_SEGMENT_MS).coerceAtLeast(0L))
        val end = endMs.coerceIn((start + MIN_SEGMENT_MS).coerceAtMost(state.durationMs), state.durationMs)
        state.copy(startMs = start, endMs = end)
    }

    fun addMergeSongs(songIds: Set<String>) {
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            val found = musicRepository.getSongsByIds(songIds.toList()).first()
                .filter { it.path.isNotBlank() && it.duration > 0L }
            edit { it.copy(mergeSongs = (it.mergeSongs + found).toImmutableList()) }
        }
    }

    fun moveMergeSong(index: Int, offset: Int) = edit { state ->
        val target = index + offset
        if (index !in state.mergeSongs.indices || target !in state.mergeSongs.indices) return@edit state
        state.copy(
            mergeSongs = state.mergeSongs.toMutableList()
                .apply { add(target, removeAt(index)) }
                .toImmutableList()
        )
    }

    fun removeMergeSong(index: Int) = edit { state ->
        state.copy(mergeSongs = state.mergeSongs.filterIndexed { i, _ -> i != index }.toImmutableList())
    }

    fun togglePreview() {
        if (_uiState.value.isPreviewing) {
            previewPlayer.stop()
            return
        }
        val segments = segments(_uiState.value)
        if (segments.isEmpty()) return
        previewPrepared = true
        previewPlayer.setMediaItems(
            segments.map { segment ->
                MediaItem.Builder()
                    .setUri(Uri.fromFile(java.io.File(segment.song.path)))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(segment.startMs)
                            .setEndPositionMs(segment.endMs)
                            .build()
                    )
                    .build()
            }
        )
        previewPlayer.prepare()
        previewPlayer.play()
    }

    fun save() {
        val state = _uiState.value
        val segments = segments(state)
        if (!state.canSave || segments.isEmpty()) return
        stopPreview()
        _uiState.update { it.copy(savingProgress = 0f, error = null) }
        saveJob = viewModelScope.launch {
            try {
                val uri = editor.save(segments, state.title.trim()) { progress ->
                    _uiState.update { if (it.savingProgress == null) it else it.copy(savingProgress = progress) }
                }
                _uiState.update { it.copy(savingProgress = null, savedUri = uri) }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(savingProgress = null) }
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AudioEditor").w(error, "Saving the edit failed")
                _uiState.update {
                    it.copy(savingProgress = null, error = context.getString(R.string.audio_editor_failed))
                }
            }
        }
    }

    fun cancelSave() {
        saveJob?.cancel()
    }

    /** Changes the edit itself, which makes a running preview out of date. */
    private fun edit(change: (AudioEditorUiState) -> AudioEditorUiState) {
        stopPreview()
        _uiState.update(change)
    }

    private fun stopPreview() {
        if (previewPrepared) previewPlayer.stop()
    }

    override fun onCleared() {
        if (previewPrepared) previewPlayer.release()
    }
}
