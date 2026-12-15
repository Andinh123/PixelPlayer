package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadDao
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber

/**
 * Notices when YouTube turns downloads away for having had too many of them, which it does for an
 * hour or more. The songs then wait, and [LinkRetryWorker] tries one of them now and then until
 * YouTube lets it through. Asking often can make the limit last, so each wait is longer than the one before.
 */
@Singleton
internal class YouTubeLimit @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: LinkDownloadDao,
    private val workManager: WorkManager
) {
    private val state by lazy { context.getSharedPreferences("youtube_limit", Context.MODE_PRIVATE) }

    /** When the next song is tried, or null when none is planned. */
    val nextTryAt: Flow<Long?> = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME).map { works ->
        works.firstOrNull { it.state == WorkInfo.State.ENQUEUED }?.nextScheduleTimeMillis
            ?.takeIf { it != Long.MAX_VALUE }
    }

    /**
     * Whether [row] failed only because YouTube has had enough for now. If so, songs that failed
     * shortly before for the same reason are set to wait too, and the next try is planned.
     */
    suspend fun isBehind(row: LinkDownloadEntity, message: String): Boolean {
        if (!row.isFromYouTube) return false
        val refusal = refusalIn(message) ?: return false
        // "Unavailable" may be true of one video. Of several in a row, with none in between that
        // worked, it is what YouTube says to somebody it has limited.
        val inARow = if (refusal == Refusal.CERTAIN) CERTAIN_AFTER else state.getInt(KEY_REFUSALS, 0) + 1
        state.edit { putInt(KEY_REFUSALS, inARow) }
        if (inARow < CERTAIN_AFTER) return false

        Timber.tag(TAG).i("YouTube is limiting downloads")
        val since = System.currentTimeMillis() - EARLIER_FAILURES_MS
        hold(
            dao.getByState(LinkDownloadStatus.FAILED.storageKey).filter {
                it.sourceKey != row.sourceKey && it.isFromYouTube && it.updatedAt >= since &&
                    it.errorMessage?.let(::refusalIn) != null
            }
        )
        plan(waitAfter(state.getInt(KEY_TRIES, 0)), ExistingWorkPolicy.KEEP)
        return true
    }

    fun onDownloaded(row: LinkDownloadEntity) {
        if (row.isFromYouTube) state.edit { clear() }
    }

    /** Sets [rows] to wait for the next try. What YouTube said about them is kept. */
    suspend fun hold(rows: List<LinkDownloadEntity>) =
        rows.forEach { setState(it, LinkDownloadStatus.WAITING, it.errorMessage) }

    suspend fun giveUp(rows: List<LinkDownloadEntity>, message: String) = rows.forEach { row ->
        setState(row, LinkDownloadStatus.FAILED, listOfNotNull(message, row.errorMessage).joinToString("\n"))
    }

    private suspend fun setState(row: LinkDownloadEntity, status: LinkDownloadStatus, message: String?) {
        dao.updateState(
            row.sourceKey, row.attemptId, status.storageKey, null, message, System.currentTimeMillis()
        )
    }

    /** Called when a try was turned away as well. False when there have been enough of them. */
    suspend fun planAnother(): Boolean {
        val tries = state.getInt(KEY_TRIES, 0) + 1
        state.edit { putInt(KEY_TRIES, tries) }
        if (tries >= MAX_TRIES) {
            state.edit { clear() }
            return false
        }
        // Follows the try that is just ending, which would otherwise stand in its own way.
        plan(waitAfter(tries), ExistingWorkPolicy.APPEND_OR_REPLACE)
        return true
    }

    suspend fun tryNow() = plan(0L, ExistingWorkPolicy.REPLACE)

    private suspend fun plan(delayMs: Long, policy: ExistingWorkPolicy) {
        workManager.enqueueUniqueWork(
            WORK_NAME,
            policy,
            OneTimeWorkRequestBuilder<LinkRetryWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        ).await()
    }

    /** Leaves some room between two songs, so that a long list is less likely to reach the limit. */
    suspend fun pause() = delay(Random.nextLong(PAUSE_MIN_MS, PAUSE_MAX_MS))

    internal enum class Refusal { CERTAIN, POSSIBLE }

    internal companion object {
        private const val TAG = "YouTubeLimit"
        private const val WORK_NAME = "link_download_youtube_limit"
        private const val KEY_REFUSALS = "refusals_in_a_row"
        private const val KEY_TRIES = "refused_tries"
        private const val CERTAIN_AFTER = 3

        /** About a day, with the waits of [waitAfter]. */
        private const val MAX_TRIES = 8
        private const val PAUSE_MIN_MS = 5_000L
        private const val PAUSE_MAX_MS = 10_000L
        private val FIRST_WAIT_MS = TimeUnit.MINUTES.toMillis(30)
        private val LONGEST_WAIT_MS = TimeUnit.HOURS.toMillis(4)
        private val EARLIER_FAILURES_MS = TimeUnit.HOURS.toMillis(24)

        private val CERTAIN = Regex(
            """rate.?limit|try again later|too many requests|HTTP Error 429|confirm you.{0,3}re not a bot""",
            RegexOption.IGNORE_CASE
        )
        private val POSSIBLE = Regex("""unavailable|(?:isn.t|is not|not) available""", RegexOption.IGNORE_CASE)

        /** Reasons that only hold for the video itself. */
        private val ABOUT_THE_VIDEO = Regex(
            """private|removed|deleted|terminated|copyright|country|members|no longer|closed|format""",
            RegexOption.IGNORE_CASE
        )

        /** Half an hour at first, then an hour, two, and four from then on. */
        fun waitAfter(tries: Int): Long = (FIRST_WAIT_MS shl tries.coerceIn(0, 8)).coerceAtMost(LONGEST_WAIT_MS)

        fun refusalIn(message: String): Refusal? = when {
            CERTAIN.containsMatchIn(message) -> Refusal.CERTAIN
            ABOUT_THE_VIDEO.containsMatchIn(message) -> null
            POSSIBLE.containsMatchIn(message) -> Refusal.POSSIBLE
            else -> null
        }
    }
}

internal val LinkDownloadEntity.isFromYouTube: Boolean get() = sourceKey.startsWith("youtube:")
