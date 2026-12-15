package com.lostf1sh.pixelplayeross.data.download

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import com.lostf1sh.pixelplayeross.ExternalPlayerActivity
import com.lostf1sh.pixelplayeross.MainActivity
import com.lostf1sh.pixelplayeross.MainActivityIntentContract
import com.lostf1sh.pixelplayeross.R
import java.util.UUID

internal object LinkDownloadNotifications {
    private const val PROGRESS_CHANNEL_ID = "link_download_progress"
    private const val RESULT_CHANNEL_ID = "link_download_results"
    private const val RESULT_TAG = "link_download_result"

    fun idFor(sourceKey: String): Int = ("link_download:$sourceKey".hashCode() and 0x3FFFFFFF) or 0x40000000

    /** @param batch which track of how many this is, when a whole list is being fetched. */
    fun progress(
        context: Context,
        workId: UUID,
        name: String?,
        percent: Int?,
        batch: Pair<Int, Int>? = null
    ): Notification {
        createChannels(context)
        val known = percent?.takeIf { it in 0..100 }
        return NotificationCompat.Builder(context, PROGRESS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(name ?: context.getString(R.string.link_download_notification_progress))
            .setContentText(
                listOfNotNull(
                    batch?.let { (position, total) ->
                        context.getString(R.string.link_batch_notification_position, position, total)
                    },
                    known?.let { "$it%" }
                ).joinToString(" · ").ifEmpty { null }
            )
            .setProgress(100, known ?: 0, known == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openDownloads(context))
            .addAction(
                0,
                context.getString(android.R.string.cancel),
                WorkManager.getInstance(context).createCancelPendingIntent(workId)
            )
            .build()
    }

    fun showComplete(context: Context, id: Int, metadata: LinkTrackMetadata, uri: Uri) {
        val play = PendingIntent.getActivity(
            context,
            id,
            Intent(Intent.ACTION_VIEW, uri, context, ExternalPlayerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        post(
            context,
            id,
            NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(metadata.title)
                .setContentText(context.getString(R.string.link_download_notification_complete, metadata.artist))
                .setAutoCancel(true)
                .setContentIntent(play)
                .addAction(0, context.getString(R.string.link_download_play), play)
                .build()
        )
    }

    fun showFailed(context: Context, id: Int, name: String, message: String) = post(
        context,
        id,
        NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.link_download_notification_failed))
            .setContentText(name)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$name\n$message"))
            .setAutoCancel(true)
            .setContentIntent(openDownloads(context))
            .build()
    )

    fun showWaiting(context: Context, id: Int, name: String) = post(
        context,
        id,
        NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.link_download_status_waiting))
            .setAutoCancel(true)
            .setContentIntent(openDownloads(context))
            .build()
    )

    fun showBatchComplete(context: Context, id: Int, saved: Int, failed: Int, waiting: Int = 0) = post(
        context,
        id,
        NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
            .setSmallIcon(
                if (saved > 0 || waiting > 0) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error
            )
            .setContentTitle(
                context.getString(
                    if (waiting > 0) R.string.link_batch_notification_paused else R.string.link_batch_notification_complete
                )
            )
            .setContentText(
                if (waiting > 0) {
                    context.getString(R.string.link_batch_notification_waiting, saved, waiting)
                } else if (failed == 0) {
                    context.resources.getQuantityString(R.plurals.link_batch_notification_saved, saved, saved)
                } else {
                    context.getString(R.string.link_batch_notification_saved_and_failed, saved, failed)
                }
            )
            .setAutoCancel(true)
            .setContentIntent(openDownloads(context))
            .build()
    )

    private fun openDownloads(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(MainActivityIntentContract.ACTION_OPEN_LINK_DOWNLOADS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    @SuppressLint("MissingPermission") // Checked right below.
    private fun post(context: Context, id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        createChannels(context)
        // Tagged, so the worker ending its foreground notification can't take this one with it.
        NotificationManagerCompat.from(context).notify(RESULT_TAG, id, notification)
    }

    private fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(
                    PROGRESS_CHANNEL_ID,
                    context.getString(R.string.link_download_channel_progress),
                    NotificationManager.IMPORTANCE_LOW
                ),
                NotificationChannel(
                    RESULT_CHANNEL_ID,
                    context.getString(R.string.link_download_channel_results),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        )
    }
}
