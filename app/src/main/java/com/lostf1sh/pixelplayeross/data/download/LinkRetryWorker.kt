package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Tries one of the songs waiting for YouTube's limit to pass. When that works the others follow,
 * and when it doesn't they all wait for the next try, which takes a different song.
 */
@HiltWorker
internal class LinkRetryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val dao: LinkDownloadDao,
    private val downloader: LinkDownloader,
    private val limit: YouTubeLimit
) : CoroutineWorker(appContext, parameters) {

    private val notificationId = LinkDownloadNotifications.idFor(ATTEMPT_PREFIX)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        downloadForegroundInfo(notificationId, notification(name = null, percent = null))

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Left behind when the app was killed during an earlier try.
        limit.hold(unfinished())
        var saved = 0
        var isLimited = false
        try {
            while (!isLimited) {
                val waiting = dao.getLongestWaiting() ?: break
                if (saved > 0) limit.pause()
                val row = waiting.copy(attemptId = "$ATTEMPT_PREFIX-${UUID.randomUUID()}")
                if (dao.claimWaiting(waiting.sourceKey, waiting.attemptId, row.attemptId) == 0) continue
                val outcome = downloader.downloadUnlessReplaced(dao, row) { name, percent ->
                    showDownloadProgress(notificationId, notification(name, percent))
                }
                if (outcome is LinkDownloadOutcome.Saved) saved++
                isLimited = outcome == LinkDownloadOutcome.Limited
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                if (stoppedBySystem) {
                    limit.hold(unfinished())
                } else {
                    limit.giveUp(unfinished() + waiting(), applicationContext.getString(R.string.link_download_cancelled))
                }
            }
            throw cancelled
        }
        if (isLimited && !limit.planAnother()) {
            limit.giveUp(waiting(), applicationContext.getString(R.string.link_download_limit_gave_up))
        }
        if (saved > 0) {
            LinkDownloadNotifications.showBatchComplete(
                applicationContext, notificationId, saved, failed = 0, waiting = waiting().size
            )
        }
        Result.success()
    }

    private suspend fun unfinished(): List<LinkDownloadEntity> =
        dao.getBatch(ATTEMPT_PREFIX).filter { LinkDownloadStatus.fromStorageKey(it.state).isActive }

    private suspend fun waiting(): List<LinkDownloadEntity> = dao.getByState(LinkDownloadStatus.WAITING.storageKey)

    private fun notification(name: String?, percent: Int?) =
        LinkDownloadNotifications.progress(applicationContext, id, name, percent)

    internal companion object {
        const val ATTEMPT_PREFIX = "limit-retry"
    }
}
