package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import android.net.Uri
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import com.yausername.youtubedl_android.YoutubeDLException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

internal sealed interface LinkDownloadOutcome {
    data class Saved(val metadata: LinkTrackMetadata, val uri: Uri) : LinkDownloadOutcome
    data class Failed(val message: String) : LinkDownloadOutcome

    /** YouTube takes no more downloads for now. The row is waiting to be tried again by itself. */
    data object Limited : LinkDownloadOutcome

    /** The row was removed, or belongs to a newer attempt by now. */
    data object Replaced : LinkDownloadOutcome
}

/**
 * Fetches one link: download, look up missing tags, write tags and cover, add to the library.
 * Keeps the link's row up to date, except when cancelled: see [recordStop].
 */
internal class LinkDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: LinkDownloadDao,
    private val engine: YtDlpEngine,
    private val library: LinkMusicLibrary,
    private val preferences: LinkDownloadPreferences,
    private val tagMatcher: MusicBrainzTagMatcher,
    private val youTubeLimit: YouTubeLimit
) {
    suspend fun download(
        row: LinkDownloadEntity,
        onProgress: suspend (name: String?, percent: Int?) -> Unit
    ): LinkDownloadOutcome {
        val workDir = File(context.cacheDir, "$WORK_DIRECTORY/${row.attemptId}")
        return try {
            fetch(row, workDir, onProgress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Link download failed")
            val message = describe(error)
            val isLimited = youTubeLimit.isBehind(row, message)
            val recorded = if (isLimited) {
                setState(row, LinkDownloadStatus.WAITING, errorMessage = message)
            } else {
                setState(row, LinkDownloadStatus.FAILED, errorMessage = message)
            }
            when {
                !recorded -> LinkDownloadOutcome.Replaced
                isLimited -> LinkDownloadOutcome.Limited
                else -> LinkDownloadOutcome.Failed(message)
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * Cancelled by the user, the row says so. Stopped by the system, for example when the network
     * dropped, it goes back to the queue: WorkManager runs it again by itself.
     */
    suspend fun recordStop(row: LinkDownloadEntity, stoppedBySystem: Boolean) {
        if (stoppedBySystem) {
            setState(row, LinkDownloadStatus.QUEUED)
        } else {
            setState(
                row,
                LinkDownloadStatus.FAILED,
                errorMessage = context.getString(R.string.link_download_cancelled)
            )
        }
    }

    private suspend fun fetch(
        row: LinkDownloadEntity,
        workDir: File,
        onProgress: suspend (name: String?, percent: Int?) -> Unit
    ): LinkDownloadOutcome {
        val preset = LinkAudioPreset(
            LinkAudioFormat.fromStorageKey(row.format),
            LinkAudioQuality.fromStorageKey(row.quality)
        )
        if (!setState(row, LinkDownloadStatus.DOWNLOADING)) return LinkDownloadOutcome.Replaced
        onProgress(row.title, null)

        val fetched = coroutineScope {
            val latestPercent = AtomicInteger(UNKNOWN_PERCENT)
            val reporter = launch { reportProgress(row, latestPercent, onProgress) }
            try {
                engine.fetchAudio(SharedLink(row.url, row.sourceKey), preset, workDir, latestPercent::set)
                    .also { youTubeLimit.onDownloaded(row) }
            } finally {
                reporter.cancel()
            }
        }

        var metadata = LinkTrackMetadata.fromInfoJson(fetched.info, fallbackUrl = row.url)
        if (!setState(row, LinkDownloadStatus.FINISHING)) return LinkDownloadOutcome.Replaced
        dao.updateNames(row.sourceKey, row.attemptId, metadata.title, metadata.artist)
        onProgress(metadata.title, null)
        if (preferences.musicBrainzMatchFlow.first()) metadata = tagMatcher.enrich(metadata)

        LinkAudioTagger.write(fetched.audio, metadata, fetched.thumbnail?.let(LinkAudioTagger::squareCover))
        val uri = library.add(fetched.audio, metadata.fileStem)
        val recorded = withContext(NonCancellable) {
            dao.complete(
                sourceKey = row.sourceKey,
                attemptId = row.attemptId,
                state = LinkDownloadStatus.COMPLETE.storageKey,
                mediaUri = uri.toString(),
                sizeBytes = fetched.audio.length(),
                updatedAt = System.currentTimeMillis()
            ) > 0
        }
        if (!recorded) {
            library.remove(uri)
            return LinkDownloadOutcome.Replaced
        }
        row.mediaUri?.let { library.remove(Uri.parse(it)) }
        return LinkDownloadOutcome.Saved(metadata, uri)
    }

    private suspend fun reportProgress(
        row: LinkDownloadEntity,
        latestPercent: AtomicInteger,
        onProgress: suspend (name: String?, percent: Int?) -> Unit
    ) {
        var reported = UNKNOWN_PERCENT
        while (true) {
            delay(PROGRESS_INTERVAL_MS)
            val percent = latestPercent.get()
            if (percent == reported) continue
            reported = percent
            setState(row, LinkDownloadStatus.DOWNLOADING, percent)
            onProgress(row.title, percent)
        }
    }

    private suspend fun setState(
        row: LinkDownloadEntity,
        status: LinkDownloadStatus,
        percent: Int? = null,
        errorMessage: String? = null
    ): Boolean = dao.updateState(
        sourceKey = row.sourceKey,
        attemptId = row.attemptId,
        state = status.storageKey,
        progressPercent = percent,
        errorMessage = errorMessage,
        updatedAt = System.currentTimeMillis()
    ) > 0

    private fun describe(error: Exception): String =
        (error as? YoutubeDLException)?.message?.let(::readableYtDlpError)
            ?: context.getString(R.string.link_download_failed_fallback)

    companion object {
        private const val TAG = "LinkDownloader"
        private const val WORK_DIRECTORY = "link_downloads"
        private const val PROGRESS_INTERVAL_MS = 700L
        private const val UNKNOWN_PERCENT = -1

        private val SITE_PREFIX = Regex("""^\s*\[[^\]]+]\s*(?:[\w-]+:\s*)?""")

        /** The reason out of yt-dlp's log, e.g. "Video unavailable", or null when it gives none. */
        internal fun readableYtDlpError(log: String): String? = log.lineSequence()
            .lastOrNull { it.startsWith("ERROR:") }
            ?.removePrefix("ERROR:")
            ?.replace(SITE_PREFIX, "")
            ?.substringBefore("; please report this issue")
            ?.substringBefore(". Use --")
            ?.trim()
            ?.take(200)
            ?.takeIf { it.isNotEmpty() }
    }
}

/** Like [LinkDownloader.download], but removing the link from the list, or starting it anew there, stops it. */
internal suspend fun LinkDownloader.downloadUnlessReplaced(
    dao: LinkDownloadDao,
    row: LinkDownloadEntity,
    onProgress: suspend (name: String?, percent: Int?) -> Unit
): LinkDownloadOutcome = coroutineScope {
    var outcome: LinkDownloadOutcome = LinkDownloadOutcome.Replaced
    val download = launch { outcome = download(row, onProgress) }
    val watcher = launch {
        dao.observeAttempt(row.sourceKey).first { it != row.attemptId }
        download.cancel()
    }
    download.join()
    watcher.cancel()
    outcome
}
