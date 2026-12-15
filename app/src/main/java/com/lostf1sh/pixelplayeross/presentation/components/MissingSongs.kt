package com.lostf1sh.pixelplayeross.presentation.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.playlist.SongListImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MissingSongsViewModel @Inject constructor(private val importer: SongListImporter) : ViewModel() {
    fun missingSongs(playlistId: String) = importer.missingSongs(playlistId)
}

/** Says how many songs of an imported playlist aren't on this device, and lists them. Hidden at none. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissingSongsBar(
    playlistId: String,
    modifier: Modifier = Modifier,
    viewModel: MissingSongsViewModel = hiltViewModel()
) {
    val missing by remember(playlistId) { viewModel.missingSongs(playlistId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var showList by remember { mutableStateOf(false) }
    if (missing.isEmpty()) return

    Surface(
        onClick = { showList = true },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAddCheck, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                text = pluralStringResource(R.plurals.song_list_missing, missing.size, missing.size),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    if (showList) {
        ModalBottomSheet(onDismissRequest = { showList = false }) {
            Text(
                text = stringResource(R.string.song_list_missing_explanation),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            LazyColumn(modifier = Modifier.navigationBarsPadding()) {
                items(missing) { song ->
                    ListItem(
                        headlineContent = { Text(song.title, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(song.artists.joinToString(", ")) }
                    )
                }
            }
        }
    }
}
