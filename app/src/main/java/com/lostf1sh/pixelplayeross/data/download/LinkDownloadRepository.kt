package com.lostf1sh.pixelplayeross.data.download

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class LinkDownloadStatus(val storageKey: String) {
    QUEUED("queued"),
    DOWNLOADING("downloading"),

    /** The audio is here; tags, cover and the move into the library are still to do. */
    FINISHING("finishing"),
    COMPLETE("complete"),

    /** Turned away by YouTube's limit, and tried again by itself later. See [YouTubeLimit]. */
    WAITING("waiting"),
    FAILED("failed");

    val isActive: Boolean get() = this == QUEUED || this == DOWNLOADING || this == FINISHING

    companion object {
        fun fromStorageKey(key: String): LinkDownloadStatus =
            entries.firstOrNull { it.storageKey == key } ?: FAILED
    }
}

@Immutable
data class LinkDownload(
    val sourceKey: String,
    val url: String,
    val title: String?,
    val artist: String?,
    val preset: LinkAudioPreset,
    val status: LinkDownloadStatus,
    val progressPercent: Int?,
    val mediaUri: String?,
    val sizeBytes: Long,
    val errorMessage: String?,
    val createdAt: Long
)

internal fun LinkDownloadEntity.toLinkDownload() = LinkDownload(
    sourceKey = sourceKey,
    url = url,
    title = title,
    artist = artist,
    preset = LinkAudioPreset(
        LinkAudioFormat.fromStorageKey(format),
        LinkAudioQuality.fromStorageKey(quality)
    ),
    status = LinkDownloadStatus.fromStorageKey(state),
    progressPercent = progressPercent,
    mediaUri = mediaUri,
    sizeBytes = sizeBytes,
    errorMessage = errorMessage,
    createdAt = createdAt
)

@Singleton
class LinkDownloadRepository @Inject internal constructor(
    private val dao: LinkDownloadDao,
    private val library: LinkMusicLibrary,
    private val workManager: WorkManager,
    private val youTubeLimit: YouTubeLimit
) {
    /** When the next song waiting for YouTube is tried, or null when that isn't planned. */
    val nextTryAt: Flow<Long?> = youTubeLimit.nextTryAt

    suspend fun tryWaitingNow() = youTubeLimit.tryNow()

    fun observeAll(): Flow<List<LinkDownload>> =
        dao.observeAll().map { rows -> rows.map(LinkDownloadEntity::toLinkDownload) }

    /** What is known about [link]; a saved file that has since been deleted counts as absent. */
    suspend fun find(link: SharedLink): LinkDownload? = withContext(Dispatchers.IO) {
        val download = dao.get(link.sourceKey)?.toLinkDownload() ?: return@withContext null
        val fileExists = download.mediaUri?.let { library.exists(Uri.parse(it)) } == true
        if (fileExists) download else download.copy(mediaUri = null)
    }

    /** Starts fetching [link]. A file saved by an earlier download stays until the new one is ready. */
    suspend fun enqueue(link: SharedLink, preset: LinkAudioPreset) =
        enqueue(link, preset, createdAt = System.currentTimeMillis())

    private suspend fun enqueue(link: SharedLink, preset: LinkAudioPreset, createdAt: Long) {
        withContext(Dispatchers.IO) {
            val attemptId = UUID.randomUUID().toString()
            dao.upsert(queuedRow(link, preset, attemptId, createdAt))
            workManager.enqueueUniqueWork(
                workName(link.sourceKey),
                ExistingWorkPolicy.REPLACE,
                downloadRequest<LinkDownloadWorker>(
                    workDataOf(
                        LinkDownloadWorker.KEY_SOURCE_KEY to link.sourceKey,
                        LinkDownloadWorker.KEY_ATTEMPT_ID to attemptId
                    )
                )
            ).await()
        }
    }

    /** Fetches [links] one after the other with the same [preset], as a single piece of work. */
    suspend fun enqueueAll(links: List<SharedLink>, preset: LinkAudioPreset) {
        if (links.isEmpty()) return
        withContext(Dispatchers.IO) {
            val batchId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            startBatch(
                batchId,
                links.mapIndexed { index, link ->
                    queuedRow(link, preset, batchAttemptId(batchId, index), createdAt = now - index)
                }
            )
        }
    }

    /** Like [retry], for many, as a single piece of work. */
    suspend fun retryAll(downloads: List<LinkDownload>) {
        if (downloads.isEmpty()) return
        withContext(Dispatchers.IO) {
            val batchId = UUID.randomUUID().toString()
            startBatch(
                batchId,
                downloads.mapIndexed { index, download ->
                    queuedRow(
                        SharedLink(url = download.url, sourceKey = download.sourceKey),
                        download.preset,
                        batchAttemptId(batchId, index),
                        createdAt = download.createdAt
                    )
                }
            )
        }
    }

    private suspend fun startBatch(batchId: String, rows: List<LinkDownloadEntity>) {
        dao.upsertAll(rows)
        workManager.enqueue(
            downloadRequest<LinkBatchDownloadWorker>(workDataOf(LinkBatchDownloadWorker.KEY_BATCH_ID to batchId))
        ).await()
    }

    private suspend fun queuedRow(
        link: SharedLink,
        preset: LinkAudioPreset,
        attemptId: String,
        createdAt: Long
    ): LinkDownloadEntity {
        val previous = dao.get(link.sourceKey)
        return LinkDownloadEntity(
            sourceKey = link.sourceKey,
            attemptId = attemptId,
            url = link.url,
            title = previous?.title,
            artist = previous?.artist,
            format = preset.format.storageKey,
            quality = preset.quality.storageKey,
            state = LinkDownloadStatus.QUEUED.storageKey,
            mediaUri = previous?.mediaUri,
            sizeBytes = previous?.sizeBytes ?: 0L,
            createdAt = createdAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    private inline fun <reified W : ListenableWorker> downloadRequest(input: Data): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<W>()
            .setInputData(input)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

    /** Keeps the place [download] has among the others, such as the rest of its list. */
    suspend fun retry(download: LinkDownload) = enqueue(
        SharedLink(url = download.url, sourceKey = download.sourceKey),
        download.preset,
        createdAt = download.createdAt
    )

    /** Stops an unfinished download, or takes a finished one off the list. The saved file stays. */
    suspend fun forget(download: LinkDownload) {
        withContext(Dispatchers.IO) {
            workManager.cancelUniqueWork(workName(download.sourceKey)).await()
            val row = dao.get(download.sourceKey) ?: return@withContext
            val savedFile = row.mediaUri?.takeIf { library.exists(Uri.parse(it)) }
            if (download.status.isActive && savedFile != null) {
                // Cancelling a replacement leaves the earlier download as it was.
                dao.upsert(
                    row.copy(
                        attemptId = UUID.randomUUID().toString(),
                        state = LinkDownloadStatus.COMPLETE.storageKey,
                        progressPercent = null,
                        errorMessage = null
                    )
                )
            } else {
                dao.delete(download.sourceKey)
            }
        }
    }

    private fun workName(sourceKey: String) = "link_download:$sourceKey"

    internal companion object {
        /** Padded, so that sorting by attempt gives the order of the list. */
        fun batchAttemptId(batchId: String, index: Int): String = "$batchId-${index.toString().padStart(6, '0')}"
    }
}
