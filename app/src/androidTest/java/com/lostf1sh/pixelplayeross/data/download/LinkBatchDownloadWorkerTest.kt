package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.database.LinkDownloadEntity
import com.lostf1sh.pixelplayeross.data.database.PixelPlayerDatabase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LinkBatchDownloadWorkerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, PixelPlayerDatabase::class.java).build()
    private val dao = database.linkDownloadDao()
    private val downloader = mockk<LinkDownloader>()
    private val started = mutableListOf<String>()

    /** What happens to a link once its turn comes; saved unless a test says otherwise. */
    private val behaviour = mutableMapOf<String, suspend (LinkDownloadEntity) -> LinkDownloadOutcome>()

    @Before
    fun setUp() {
        coEvery { downloader.download(any(), any()) } coAnswers {
            val row = firstArg<LinkDownloadEntity>()
            started += row.sourceKey
            behaviour[row.sourceKey]?.invoke(row) ?: save(row)
        }
        coEvery { downloader.recordStop(any(), any()) } coAnswers {
            setState(firstArg(), LinkDownloadStatus.QUEUED)
        }
    }

    @After
    fun tearDown() = database.close()

    private suspend fun setState(row: LinkDownloadEntity, status: LinkDownloadStatus) =
        dao.updateState(row.sourceKey, row.attemptId, status.storageKey, null, null, 1L)

    private suspend fun save(row: LinkDownloadEntity): LinkDownloadOutcome {
        dao.complete(row.sourceKey, row.attemptId, LinkDownloadStatus.COMPLETE.storageKey, "content://x", 1L, 1L)
        return LinkDownloadOutcome.Saved(mockk(), Uri.EMPTY)
    }

    private suspend fun queue(vararg keys: String) = dao.upsertAll(
        keys.mapIndexed { index, key ->
            LinkDownloadEntity(
                sourceKey = key,
                attemptId = LinkDownloadRepository.batchAttemptId(BATCH, index),
                url = "https://example.com/$key",
                title = null,
                artist = null,
                format = "opus",
                quality = "best",
                state = LinkDownloadStatus.QUEUED.storageKey,
                createdAt = 0L,
                updatedAt = 0L
            )
        }
    )

    private fun worker() = TestListenableWorkerBuilder<LinkBatchDownloadWorker>(context)
        .setInputData(workDataOf(LinkBatchDownloadWorker.KEY_BATCH_ID to BATCH))
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = LinkBatchDownloadWorker(appContext, workerParameters, dao, downloader, mockk(relaxed = true))
        })
        .build()

    private suspend fun stateOf(key: String) = dao.get(key)?.let { LinkDownloadStatus.fromStorageKey(it.state) }

    @Test
    fun fetchesEveryLinkInListOrder_andGoesOnAfterAFailure() = runBlocking {
        queue("c", "a", "b")
        behaviour["a"] = { row ->
            setState(row, LinkDownloadStatus.FAILED)
            LinkDownloadOutcome.Failed("gone")
        }

        assertThat(worker().doWork()).isEqualTo(ListenableWorker.Result.success())

        assertThat(started).containsExactly("c", "a", "b").inOrder()
        assertThat(stateOf("a")).isEqualTo(LinkDownloadStatus.FAILED)
        assertThat(stateOf("b")).isEqualTo(LinkDownloadStatus.COMPLETE)
    }

    @Test
    fun removingTheRunningLink_stopsOnlyThatOne() = runBlocking {
        queue("a", "b")
        val running = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        behaviour["a"] = {
            running.complete(Unit)
            try {
                awaitCancellation()
            } catch (cancelled: CancellationException) {
                stopped.complete(Unit)
                throw cancelled
            }
        }

        val work = async(Dispatchers.IO) { worker().doWork() }
        withTimeout(10_000) {
            running.await()
            dao.delete("a")
            stopped.await()
            work.await()
        }

        assertThat(started).containsExactly("a", "b").inOrder()
        assertThat(stateOf("b")).isEqualTo(LinkDownloadStatus.COMPLETE)
    }

    @Test
    fun stoppedHalfway_goesOnWhereItWas() = runBlocking {
        queue("a", "b", "c")
        val running = CompletableDeferred<Unit>()
        behaviour["b"] = {
            running.complete(Unit)
            awaitCancellation()
        }
        val work = launch(Dispatchers.IO) { worker().doWork() }
        withTimeout(10_000) {
            running.await()
            work.cancelAndJoin()
        }
        assertThat(stateOf("a")).isEqualTo(LinkDownloadStatus.COMPLETE)
        assertThat(stateOf("b")).isEqualTo(LinkDownloadStatus.QUEUED)

        behaviour.clear()
        started.clear()
        worker().doWork()

        assertThat(started).containsExactly("b", "c").inOrder()
    }

    private companion object {
        const val BATCH = "11111111-2222-3333-4444-555555555555"
    }
}
