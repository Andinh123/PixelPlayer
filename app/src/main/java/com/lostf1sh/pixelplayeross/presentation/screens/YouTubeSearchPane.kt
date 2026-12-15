package com.lostf1sh.pixelplayeross.presentation.screens

import android.icu.text.CompactDecimalFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadStatus
import com.lostf1sh.pixelplayeross.data.download.YouTubeVideo
import com.lostf1sh.pixelplayeross.presentation.components.MiniPlayerHeight
import com.lostf1sh.pixelplayeross.presentation.components.SmartImage
import com.lostf1sh.pixelplayeross.presentation.viewmodel.YouTubeSearchUiState
import java.util.Locale

/** Chooses between searching YouTube and the songs on this device. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchSourceSwitch(
    isYouTube: Boolean,
    onChange: (isYouTube: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        listOf(true to R.string.youtube_source, false to R.string.youtube_source_library)
            .forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = isYouTube == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
    }
}

/**
 * The videos a search on YouTube found. Tapping one plays its sound.
 *
 * @param downloads how far the download of each video is, by [YouTubeVideo.link]'s source key.
 * @param playingId the id of the song in the player.
 */
@Composable
internal fun YouTubeSearchPane(
    state: YouTubeSearchUiState,
    downloads: Map<String, LinkDownloadStatus>,
    playingId: String?,
    bottomBarHeight: Dp,
    onListen: (YouTubeVideo) -> Unit,
    onDownload: (YouTubeVideo) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        state.failure?.let { failure ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = failure.reason?.let { stringResource(R.string.link_downloads_waiting_reason, it) }
                        ?: stringResource(R.string.youtube_search_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        when {
            state.isSearching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.youtube_searching),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            state.query == null -> YouTubeMessage(
                title = stringResource(R.string.youtube_search_title),
                text = stringResource(R.string.youtube_search_explanation)
            )
            state.videos.isEmpty() -> if (state.failure == null) {
                YouTubeMessage(title = stringResource(R.string.youtube_search_nothing), text = "")
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, top = 8.dp, end = 8.dp, bottom = bottomBarHeight + MiniPlayerHeight + 30.dp
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(state.videos, key = YouTubeVideo::id) { video ->
                    VideoRow(
                        video = video,
                        download = downloads[video.link.sourceKey],
                        isLoading = state.loadingId == video.id,
                        isPlaying = playingId == "external:youtube:${video.id}",
                        onListen = { onListen(video) },
                        onDownload = { onDownload(video) }
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubeMessage(title: String, text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun VideoRow(
    video: YouTubeVideo,
    download: LinkDownloadStatus?,
    isLoading: Boolean,
    isPlaying: Boolean,
    onListen: () -> Unit,
    onDownload: () -> Unit
) {
    val views = remember(video.viewCount) {
        video.viewCount?.let {
            CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT).format(it)
        }
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isPlaying) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(onClick = onListen)
                .padding(6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(112.dp)
                    .aspectRatio(16f / 9f)
            ) {
                SmartImage(
                    model = video.thumbnailUrl,
                    contentDescription = null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxSize()
                )
                if (isLoading) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        video.channel.takeIf { it.isNotEmpty() },
                        DateUtils.formatElapsedTime(video.durationMs / 1000),
                        views?.let { stringResource(R.string.youtube_views, it) }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when {
                download?.isActive == true || download == LinkDownloadStatus.WAITING ->
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    }
                else -> IconButton(onClick = onDownload) {
                    val isSaved = download == LinkDownloadStatus.COMPLETE
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                        contentDescription = stringResource(
                            if (isSaved) R.string.link_download_available else R.string.link_download_action
                        ),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
