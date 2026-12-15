package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import com.lostf1sh.pixelplayeross.data.database.PixelPlayerDatabase
import com.yausername.youtubedl_android.YoutubeDLException
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YouTubeLimitDeviceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, PixelPlayerDatabase::class.java).build()
    private val dao = database.linkDownloadDao()
    private val engine = mockk<YtDlpEngine>()
    private val asked = mutableListOf<String>()
    private var answer = "ERROR: [youtube] x: This video is unavailable"

    private lateinit var limit: YouTubeLimit
    private lateinit var downloader: LinkDownloader

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        context.getSharedPreferences("youtube_limit", Context.MODE_PRIVATE).edit().clear().commit()
        limit = YouTubeLimit(context, dao, WorkManager.getInstance(context))
        downloader = LinkDownloader(context, dao, engine, mockk(), mockk(), mockk(), limit)
        coEvery { engine.fetchAudio(any(), any(), any(), any()) } coAnswers {
            asked += firstArg<SharedLink>().sourceKey
            throw YoutubeDLException(answer)
        }
    }

    @After
    fun tearDown() = database.close()

    private suspend fun queue(vararg keys: String) = dao.upsertAll(
        keys.mapIndexed { index, key ->
            LinkDownloadEntity(
                sourceKey = key, attemptId = LinkDownloadRepository.batchAttemptId(BATCH, index),
                url = "https://example.com/$key", title = null, artist = null, format = "opus", quality = "best",
                state = LinkDownloadStatus.QUEUED.storageKey, createdAt = 100L - index, updatedAt = 0L
            )
        }
    )

    private suspend fun states() = dao.observeAll().first().associate { it.sourceKey to it.state }

    private inline fun <reified W : CoroutineWorker> run(crossinline create: (WorkerParameters) -> W) = runBlocking {
        TestListenableWorkerBuilder<W>(context)
            .setInputData(workDataOf(LinkBatchDownloadWorker.KEY_BATCH_ID to BATCH))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(c: Context, name: String, parameters: WorkerParameters): ListenableWorker =
                    create(parameters)
            })
            .build()
            .doWork()
    }

    private fun runBatch() = run { LinkBatchDownloadWorker(context, it, dao, downloader, limit) }
    private fun runRetry(with: LinkDownloader = downloader) = run { LinkRetryWorker(context, it, dao, with, limit) }

    @Test
    fun severalRefusalsInARow_holdTheWholeListAndPlanATry(): Unit = runBlocking {
        queue("youtube:a", "youtube:b", "youtube:c", "youtube:d", "https://soundcloud.com/x")
        runBatch()

        // Nobody asked for "d" once the limit was clear; another site isn't concerned by it.
        assertThat(asked).containsExactly("youtube:a", "youtube:b", "youtube:c", "https://soundcloud.com/x").inOrder()
        assertThat(states()).containsExactly(
            "youtube:a", "waiting", "youtube:b", "waiting", "youtube:c", "waiting", "youtube:d", "waiting",
            "https://soundcloud.com/x", "failed"
        )
        val wait = limit.nextTryAt.first()!! - System.currentTimeMillis()
        assertThat(TimeUnit.MILLISECONDS.toMinutes(wait)).isIn(com.google.common.collect.Range.closed(28L, 30L))
    }

    @Test
    fun oneUnavailableVideo_justFails(): Unit = runBlocking {
        queue("youtube:a")
        runBatch()

        assertThat(states()).containsExactly("youtube:a", "failed")
        assertThat(limit.nextTryAt.first()).isNull()
    }

    @Test
    fun whileTheLimitLasts_eachTryTakesOneOtherSong(): Unit = runBlocking {
        answer = "ERROR: [youtube] x: This content isn't available, try again later"
        queue("youtube:a", "youtube:b")
        runBatch()
        assertThat(asked).containsExactly("youtube:a")
        asked.clear()

        runRetry()
        Thread.sleep(5)
        runRetry()

        assertThat(asked.toSet()).containsExactly("youtube:a", "youtube:b")
        assertThat(asked).hasSize(2)
        assertThat(states().values.toSet()).containsExactly("waiting")
        assertThat(dao.observeAll().first().map { it.errorMessage }.toSet())
            .containsExactly("This content isn't available, try again later")
    }

    @Test
    fun onceATryWorks_theRestFollow(): Unit = runBlocking {
        queue("youtube:a", "youtube:b")
        limit.hold(dao.getBatch(BATCH))
        val working = mockk<LinkDownloader>()
        coEvery { working.download(any(), any()) } coAnswers {
            val row = firstArg<LinkDownloadEntity>()
            dao.complete(row.sourceKey, row.attemptId, LinkDownloadStatus.COMPLETE.storageKey, "content://x", 1L, 1L)
            LinkDownloadOutcome.Saved(
                LinkTrackMetadata.fromInfoJson(org.json.JSONObject(), fallbackUrl = row.url), Uri.EMPTY
            )
        }

        runRetry(working)

        assertThat(states().values.toSet()).containsExactly("complete")
    }

    private companion object {
        const val BATCH = "99999999-2222-3333-4444-555555555555"
    }
}
