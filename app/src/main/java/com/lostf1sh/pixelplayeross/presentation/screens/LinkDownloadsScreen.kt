package com.lostf1sh.pixelplayeross.presentation.screens

import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.download.LinkDownload
import com.lostf1sh.pixelplayeross.data.download.LinkDownloadStatus
import com.lostf1sh.pixelplayeross.presentation.components.FailedDownloadMenu
import com.lostf1sh.pixelplayeross.presentation.components.LinkDownloadSheet
import com.lostf1sh.pixelplayeross.presentation.components.MiniPlayerHeight
import com.lostf1sh.pixelplayeross.presentation.components.qualityLabel
import com.lostf1sh.pixelplayeross.presentation.viewmodel.LinkDownloadsViewModel

/** Some file managers don't know a .txt file for what it is, and offer it as plain bytes. */
private val LINK_FILE_TYPES = arrayOf("text/*", "application/octet-stream")

/** Everything fetched from web links, and a field to paste a new one into. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkDownloadsScreen(
    onBack: () -> Unit,
    onPlay: (Uri) -> Unit,
    viewModel: LinkDownloadsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val preset by viewModel.preset.collectAsStateWithLifecycle()
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val nextTryAt by viewModel.nextTryAt.collectAsStateWithLifecycle()
    var linkText by rememberSaveable { mutableStateOf("") }

    val linkFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::openFile)
    }

    prompt?.let { current ->
        LinkDownloadSheet(
            prompt = current,
            preset = preset,
            onPresetChange = viewModel::setPreset,
            onDownload = { link ->
                viewModel.download(link)
                viewModel.dismissPrompt()
                linkText = ""
            },
            onDownloadAll = { links ->
                viewModel.downloadAll(links)
                viewModel.dismissPrompt()
            },
            onPlay = { uri ->
                viewModel.dismissPrompt()
                onPlay(uri)
            },
            onDismiss = viewModel::dismissPrompt
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(R.string.link_downloads_title), fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.auth_cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { scaffoldPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = scaffoldPadding.calculateTopPadding() + 12.dp,
                end = 16.dp,
                bottom = scaffoldPadding.calculateBottomPadding() + MiniPlayerHeight + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "link_input") {
                LinkInputCard(
                    text = linkText,
                    onTextChange = { linkText = it },
                    onSubmit = { viewModel.openPrompt(linkText) },
                    onImportFile = { linkFilePicker.launch(LINK_FILE_TYPES) }
                )
            }
            if (state.isEmpty) {
                item(key = "empty") { EmptyDownloads() }
            }
            downloadSection(R.string.link_downloads_active_section, state.active, viewModel, onPlay)
            downloadSection(
                R.string.link_downloads_waiting_section, state.waiting, viewModel, onPlay,
                actionRes = R.string.link_downloads_try_now,
                onAction = viewModel::tryWaitingNow,
                explanation = {
                    val plan = nextTryAt?.let {
                        stringResource(
                            R.string.link_downloads_waiting_until,
                            DateFormat.getTimeFormat(LocalContext.current).format(it)
                        )
                    } ?: stringResource(R.string.link_downloads_waiting_explanation)
                    val reason = state.waiting.firstNotNullOfOrNull { it.errorMessage }
                        ?.let { stringResource(R.string.link_downloads_waiting_reason, it) }
                    listOfNotNull(plan, reason).joinToString("\n\n")
                }
            )
            downloadSection(
                R.string.link_downloads_failed_section, state.failed, viewModel, onPlay,
                actionRes = R.string.link_downloads_retry_all,
                onAction = { viewModel.retryAll(state.failed) }
            )
            downloadSection(R.string.link_downloads_completed_section, state.completed, viewModel, onPlay)
        }
    }
}

private fun LazyListScope.downloadSection(
    titleRes: Int,
    downloads: List<LinkDownload>,
    viewModel: LinkDownloadsViewModel,
    onPlay: (Uri) -> Unit,
    actionRes: Int? = null,
    onAction: () -> Unit = {},
    explanation: (@Composable () -> String)? = null
) {
    if (downloads.isEmpty()) return
    item(key = "section_$titleRes") {
        Column(modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (actionRes != null) {
                    TextButton(onClick = onAction) { Text(stringResource(actionRes)) }
                }
            }
            if (explanation != null) {
                Text(
                    text = explanation(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    items(downloads, key = LinkDownload::sourceKey) { download ->
        DownloadCard(
            download = download,
            onPlay = download.mediaUri?.let { uri -> { onPlay(Uri.parse(uri)) } },
            onRetry = { viewModel.retry(download) },
            onRemove = { viewModel.forget(download) }
        )
    }
}

@Composable
private fun LinkInputCard(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onImportFile: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        onSubmit()
    }
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.link_downloads_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.link_downloads_input_label)) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) submit() })
            )
            Button(
                onClick = submit,
                enabled = text.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.link_download_action))
            }
            OutlinedButton(
                onClick = onImportFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.link_batch_import_file))
            }
            Text(
                text = stringResource(R.string.link_batch_import_file_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DownloadCard(
    download: LinkDownload,
    onPlay: (() -> Unit)?,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val failed = download.status == LinkDownloadStatus.FAILED
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusBadge(failed = failed)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = download.title ?: download.url,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                download.artist?.let { artist ->
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = statusLine(download),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (download.status.isActive) {
                    Spacer(Modifier.height(8.dp))
                    val percent = download.progressPercent?.takeIf { it in 0..100 }
                    if (percent != null) {
                        LinearProgressIndicator(
                            progress = { percent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (failed) {
                IconButton(onClick = onRetry) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.link_download_retry),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (download.status == LinkDownloadStatus.COMPLETE && onPlay != null) {
                IconButton(onClick = onPlay) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.link_download_play),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (failed) {
                FailedDownloadMenu(
                    url = download.url,
                    errorMessage = download.errorMessage,
                    onRetry = onRetry,
                    onRemove = onRemove
                )
            } else {
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(
                            if (download.status.isActive) android.R.string.cancel else R.string.link_download_forget
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(failed: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(46.dp)
            .background(if (failed) colors.errorContainer else colors.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (failed) Icons.Rounded.Error else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = if (failed) colors.onErrorContainer else colors.onSecondaryContainer
        )
    }
}

@Composable
private fun statusLine(download: LinkDownload): String = when (download.status) {
    LinkDownloadStatus.QUEUED -> stringResource(R.string.link_download_status_queued)
    LinkDownloadStatus.DOWNLOADING -> download.progressPercent?.takeIf { it in 0..100 }
        ?.let { stringResource(R.string.link_download_status_percent, it) }
        ?: stringResource(R.string.link_download_status_preparing)
    LinkDownloadStatus.FINISHING -> stringResource(R.string.link_download_status_finishing)
    LinkDownloadStatus.WAITING -> stringResource(R.string.link_download_status_waiting)
    LinkDownloadStatus.FAILED ->
        download.errorMessage ?: stringResource(R.string.link_download_failed_fallback)
    LinkDownloadStatus.COMPLETE -> listOf(
        stringResource(download.preset.format.labelRes),
        qualityLabel(download.preset),
        Formatter.formatShortFileSize(LocalContext.current, download.sizeBytes)
    ).joinToString(" · ")
}

@Composable
private fun EmptyDownloads() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.Download,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.link_downloads_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.link_downloads_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
