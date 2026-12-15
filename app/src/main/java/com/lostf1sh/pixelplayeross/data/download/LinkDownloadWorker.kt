package com.lostf1sh.pixelplayeross.data.download

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Fetches one link, with its own notification. */
@HiltWorker
internal class LinkDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val dao: LinkDownloadDao,
    private val downloader: LinkDownloader
) : CoroutineWorker(appContext, parameters) {

    private val sourceKey = inputData.getString(KEY_SOURCE_KEY).orEmpty()
    private val attemptId = inputData.getString(KEY_ATTEMPT_ID).orEmpty()
    private val notificationId = LinkDownloadNotifications.idFor(sourceKey)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        downloadForegroundInfo(notificationId, notification(name = null, percent = null))

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val row = dao.get(sourceKey)?.takeIf { it.attemptId == attemptId }
            ?: return@withContext Result.success()
        val outcome = try {
            downloader.download(row) { name, percent ->
                showDownloadProgress(notificationId, notification(name, percent))
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { downloader.recordStop(row, stoppedBySystem) }
            throw cancelled
        }
        when (outcome) {
            is LinkDownloadOutcome.Saved -> LinkDownloadNotifications.showComplete(
                applicationContext, notificationId, outcome.metadata, outcome.uri
            )
            is LinkDownloadOutcome.Failed -> {
                LinkDownloadNotifications.showFailed(
                    applicationContext, notificationId, row.title ?: row.url, outcome.message
                )
                return@withContext Result.failure()
            }
            LinkDownloadOutcome.Limited -> LinkDownloadNotifications.showWaiting(
                applicationContext, notificationId, row.title ?: row.url
            )
            LinkDownloadOutcome.Replaced -> Unit
        }
        Result.success()
    }

    private fun notification(name: String?, percent: Int?) =
        LinkDownloadNotifications.progress(applicationContext, id, name, percent)

    companion object {
        const val KEY_SOURCE_KEY = "source_key"
        const val KEY_ATTEMPT_ID = "attempt_id"
    }
}

/** Whether a cancelled worker was stopped by Android, which runs it again, rather than by the user. */
internal val CoroutineWorker.stoppedBySystem: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        stopReason != WorkInfo.STOP_REASON_CANCELLED_BY_APP

/** Android may refuse a foreground service from the background; the download goes on without. */
internal suspend fun CoroutineWorker.showDownloadProgress(notificationId: Int, notification: Notification) {
    try {
        setForeground(downloadForegroundInfo(notificationId, notification))
    } catch (error: IllegalStateException) {
        if (error is CancellationException) throw error
        Timber.tag("LinkDownloadWorker").d(error, "Downloading without a foreground service")
    }
}

internal fun downloadForegroundInfo(notificationId: Int, notification: Notification) =
    ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
