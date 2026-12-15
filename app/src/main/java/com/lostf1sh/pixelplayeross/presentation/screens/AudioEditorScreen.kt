package com.lostf1sh.pixelplayeross.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditMode
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditorUiState
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditorViewModel
import com.lostf1sh.pixelplayeross.presentation.viewmodel.segments
import java.util.Locale

private const val NUDGE_MS = 500L

private fun AudioEditMode.labelRes() = when (this) {
    AudioEditMode.TRIM -> R.string.audio_editor_trim
    AudioEditMode.CUT -> R.string.audio_editor_cut
    AudioEditMode.MERGE -> R.string.audio_editor_merge
}

private fun AudioEditMode.explanationRes() = when (this) {
    AudioEditMode.TRIM -> R.string.audio_editor_trim_desc
    AudioEditMode.CUT -> R.string.audio_editor_cut_desc
    AudioEditMode.MERGE -> R.string.audio_editor_merge_desc
}

/** Trims, cuts and joins songs. Every edit is saved as a new song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioEditorScreen(
    state: AudioEditorUiState,
    viewModel: AudioEditorViewModel,
    onAddSongs: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.audio_editor_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.auth_cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            val song = state.song
            if (song != null) {
                SongHeading(song)
                ModePicker(state.mode, viewModel::setMode)
                if (state.mode == AudioEditMode.MERGE) {
                    MergeList(state, viewModel, onAddSongs)
                } else {
                    SelectionControls(state, viewModel)
                }
                ResultControls(state, viewModel)
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun SongHeading(song: Song) {
    Column {
        Text(song.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            text = "${song.displayArtist} · ${preciseTime(song.duration)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModePicker(mode: AudioEditMode, onChange: (AudioEditMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            AudioEditMode.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = mode == entry,
                    onClick = { onChange(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index, AudioEditMode.entries.size),
                    label = { Text(stringResource(entry.labelRes())) }
                )
            }
        }
        Text(
            text = stringResource(mode.explanationRes()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionControls(state: AudioEditorUiState, viewModel: AudioEditorViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RangeSlider(
            value = state.startMs.toFloat()..state.endMs.toFloat(),
            onValueChange = { viewModel.setSelection(it.start.toLong(), it.endInclusive.toLong()) },
            valueRange = 0f..state.durationMs.toFloat(),
            // The handles start at the screen edges, where a drag would otherwise go back.
            modifier = Modifier.systemGestureExclusion()
        )
        NudgeRow(R.string.audio_editor_start, state.startMs) {
            viewModel.setSelection(state.startMs + it, state.endMs)
        }
        NudgeRow(R.string.audio_editor_end, state.endMs) {
            viewModel.setSelection(state.startMs, state.endMs + it)
        }
    }
}

/** The slider gets close; these set the edge exactly. */
@Composable
private fun NudgeRow(labelRes: Int, valueMs: Long, onNudge: (Long) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(labelRes), modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { onNudge(-NUDGE_MS) }) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.audio_editor_earlier))
        }
        Text(
            text = preciseTime(valueMs),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        FilledTonalIconButton(onClick = { onNudge(NUDGE_MS) }) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.audio_editor_later))
        }
    }
}

@Composable
private fun MergeList(state: AudioEditorUiState, viewModel: AudioEditorViewModel, onAddSongs: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.mergeSongs.forEachIndexed { index, song ->
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${song.displayArtist} · ${preciseTime(song.duration)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = { viewModel.moveMergeSong(index, -1) }, enabled = index > 0) {
                        Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.audio_editor_move_up))
                    }
                    IconButton(
                        onClick = { viewModel.moveMergeSong(index, 1) },
                        enabled = index < state.mergeSongs.lastIndex
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.audio_editor_move_down))
                    }
                    IconButton(onClick = { viewModel.removeMergeSong(index) }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.audio_editor_remove_song))
                    }
                }
            }
        }
        FilledTonalButton(onClick = onAddSongs, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.audio_editor_add_songs))
        }
    }
}

@Composable
private fun ResultControls(state: AudioEditorUiState, viewModel: AudioEditorViewModel) {
    val result = segments(state)
    val saving = state.savingProgress
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (result.isNotEmpty()) {
            Text(
                text = stringResource(R.string.audio_editor_result, preciseTime(result.sumOf { it.durationMs })),
                style = MaterialTheme.typography.titleMedium
            )
        }
        OutlinedTextField(
            value = state.title,
            onValueChange = viewModel::setTitle,
            label = { Text(stringResource(R.string.audio_editor_name)) },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        )
        if (saving != null) {
            LinearProgressIndicator(progress = { saving }, modifier = Modifier.fillMaxWidth())
            FilledTonalButton(onClick = viewModel::cancelSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(android.R.string.cancel))
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = viewModel::togglePreview,
                enabled = result.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            ) {
                Icon(if (state.isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (state.isPreviewing) R.string.audio_editor_stop else R.string.audio_editor_preview
                    )
                )
            }
            Button(
                onClick = viewModel::save,
                enabled = state.canSave,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.audio_editor_save))
            }
        }
    }
}

/** "3:07.5". */
internal fun preciseTime(ms: Long): String {
    val tenths = ms / 100
    return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10)
}
