package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Fetches the links of an imported list one after the other, with one notification for them all.
 *
 * The rows say what is left to do, so after being stopped it goes on where it was. A link that
 * fails, or that the user takes off the list, doesn't keep the others from being fetched.
 */
@HiltWorker
internal class LinkBatchDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val dao: LinkDownloadDao,
    private val downloader: LinkDownloader,
    private val limit: YouTubeLimit
) : CoroutineWorker(appContext, parameters) {

    private val batchId = inputData.getString(KEY_BATCH_ID).orEmpty()
    private val notificationId = LinkDownloadNotifications.idFor(batchId)

    override suspend fun getForegroundInfo(): ForegroundInfo = downloadForegroundInfo(
        notificationId,
        LinkDownloadNotifications.progress(applicationContext, id, name = null, percent = null)
    )

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (batchId.isEmpty()) return@withContext Result.failure()
        var cameFromYouTube = false
        try {
            while (true) {
                val rows = dao.getBatch(batchId)
                val left = rows.filter { it.isActive }
                val next = left.firstOrNull() ?: break
                if (cameFromYouTube && next.isFromYouTube) limit.pause()
                cameFromYouTube = next.isFromYouTube
                val position = rows.size - left.size + 1
                val outcome = downloader.downloadUnlessReplaced(dao, next) { name, percent ->
                    showDownloadProgress(
                        notificationId,
                        LinkDownloadNotifications.progress(
                            applicationContext, id, name, percent, batch = position to rows.size
                        )
                    )
                }
                // Asking on would only make YouTube's limit last longer.
                if (outcome == LinkDownloadOutcome.Limited) {
                    limit.hold(dao.getBatch(batchId).filter { it.isActive && it.isFromYouTube })
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                dao.getBatch(batchId).filter { it.isActive }.forEach { downloader.recordStop(it, stoppedBySystem) }
            }
            throw cancelled
        }
        showResult()
        Result.success()
    }

    private suspend fun showResult() {
        val states = dao.getBatch(batchId).map { LinkDownloadStatus.fromStorageKey(it.state) }
        if (states.isEmpty()) return
        LinkDownloadNotifications.showBatchComplete(
            applicationContext,
            notificationId,
            saved = states.count { it == LinkDownloadStatus.COMPLETE },
            failed = states.count { it == LinkDownloadStatus.FAILED },
            waiting = states.count { it == LinkDownloadStatus.WAITING }
        )
    }

    private val LinkDownloadEntity.isActive: Boolean get() = LinkDownloadStatus.fromStorageKey(state).isActive

    companion object {
        const val KEY_BATCH_ID = "batch_id"
    }
}
