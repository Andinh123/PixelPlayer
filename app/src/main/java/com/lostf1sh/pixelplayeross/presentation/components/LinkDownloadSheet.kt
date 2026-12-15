package com.lostf1sh.pixelplayeross.presentation.components

import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.download.LinkAudioFormat
import com.lostf1sh.pixelplayeross.data.download.LinkAudioPreset
import com.lostf1sh.pixelplayeross.data.download.LinkAudioQuality
import com.lostf1sh.pixelplayeross.data.download.LinkDownload
import com.lostf1sh.pixelplayeross.data.download.SharedLink
import com.lostf1sh.pixelplayeross.presentation.viewmodel.LinkPrompt

/** Asks for format and quality before fetching a link, or offers the copy that is already there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkDownloadSheet(
    prompt: LinkPrompt,
    preset: LinkAudioPreset,
    onPresetChange: (LinkAudioPreset) -> Unit,
    onDownload: (SharedLink) -> Unit,
    onDownloadAll: (List<SharedLink>) -> Unit,
    onPlay: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.link_download_sheet_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            when (prompt) {
                LinkPrompt.Checking -> Unit
                LinkPrompt.NoLink -> PromptMessage(stringResource(R.string.link_download_no_link))
                LinkPrompt.Playlist -> PromptMessage(stringResource(R.string.link_download_playlist_unsupported))
                LinkPrompt.UnreadableFile -> PromptMessage(stringResource(R.string.link_batch_unreadable_file))
                is LinkPrompt.Batch -> BatchPrompt(
                    prompt = prompt,
                    preset = preset,
                    onPresetChange = onPresetChange,
                    onDownload = { onDownloadAll(prompt.links) }
                )
                is LinkPrompt.Ready -> ReadyPrompt(
                    prompt = prompt,
                    preset = preset,
                    onPresetChange = onPresetChange,
                    onDownload = { onDownload(prompt.link) },
                    onPlay = onPlay
                )
            }
        }
    }
}

@Composable
private fun PromptMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ReadyPrompt(
    prompt: LinkPrompt.Ready,
    preset: LinkAudioPreset,
    onPresetChange: (LinkAudioPreset) -> Unit,
    onDownload: () -> Unit,
    onPlay: (Uri) -> Unit
) {
    val existing = prompt.existing
    val savedUri = existing?.mediaUri
    Text(
        text = prompt.link.url,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
    when {
        existing?.status?.isActive == true ->
            PromptMessage(stringResource(R.string.link_download_already_running))
        existing != null && savedUri != null ->
            AvailableCard(download = existing, onPlay = { onPlay(Uri.parse(savedUri)) })
    }
    if (existing?.status?.isActive == true) return

    LinkPresetPicker(preset = preset, onPresetChange = onPresetChange)

    val label = if (savedUri != null) R.string.link_download_again else R.string.link_download_action
    DownloadButton(text = stringResource(label), onClick = onDownload)
}

/** One choice of format and quality for every link of a file, and what is left out of it and why. */
@Composable
private fun BatchPrompt(
    prompt: LinkPrompt.Batch,
    preset: LinkAudioPreset,
    onPresetChange: (LinkAudioPreset) -> Unit,
    onDownload: () -> Unit
) {
    val count = prompt.links.size
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PromptMessage(
            if (count > 0) {
                pluralStringResource(R.plurals.link_batch_ready, count, count)
            } else {
                stringResource(R.string.link_batch_nothing_to_download)
            }
        )
        SkippedLinks(R.plurals.link_batch_saved, prompt.savedCount)
        SkippedLinks(R.plurals.link_batch_running, prompt.runningCount)
        SkippedLinks(R.plurals.link_batch_playlists, prompt.playlistCount)
        SkippedLinks(R.plurals.link_batch_unreadable_lines, prompt.unreadableLineCount)
    }
    if (count == 0) return

    LinkPresetPicker(preset = preset, onPresetChange = onPresetChange)
    DownloadButton(
        text = pluralStringResource(R.plurals.link_batch_action, count, count),
        onClick = onDownload
    )
}

@Composable
private fun SkippedLinks(@PluralsRes textRes: Int, count: Int) {
    if (count == 0) return
    Text(
        text = pluralStringResource(textRes, count, count),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DownloadButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = CircleShape
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun AvailableCard(download: LinkDownload, onPlay: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.link_download_available),
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = download.title ?: download.url,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.link_download_play))
            }
        }
    }
}

/** Format first, then quality, whose bitrates depend on the format. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LinkPresetPicker(
    preset: LinkAudioPreset,
    onPresetChange: (LinkAudioPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.link_download_format),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            LinkAudioFormat.entries.forEachIndexed { index, format ->
                SegmentedButton(
                    selected = preset.format == format,
                    onClick = { onPresetChange(preset.copy(format = format)) },
                    shape = SegmentedButtonDefaults.itemShape(index, LinkAudioFormat.entries.size),
                    label = { Text(stringResource(format.labelRes)) }
                )
            }
        }
        Text(
            text = stringResource(preset.format.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = stringResource(R.string.link_download_quality),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkAudioQuality.entries.forEach { quality ->
                FilterChip(
                    selected = preset.quality == quality,
                    onClick = { onPresetChange(preset.copy(quality = quality)) },
                    label = { Text(qualityLabel(preset.copy(quality = quality))) }
                )
            }
        }
    }
}

/** "High · 256 kbps", or "Best · original" when the site's stream is kept as it is. */
@Composable
internal fun qualityLabel(preset: LinkAudioPreset): String {
    val name = stringResource(preset.quality.labelRes)
    return preset.bitrateKbps?.let { stringResource(R.string.link_download_quality_kbps, name, it) }
        ?: stringResource(R.string.link_download_quality_original, name)
}
