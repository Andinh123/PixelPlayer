package com.lostf1sh.pixelplayeross.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LinkDownloadDao {
    @Upsert
    suspend fun upsert(entity: LinkDownloadEntity)

    @Upsert
    suspend fun upsertAll(entities: List<LinkDownloadEntity>)

    /** The latest requests first, and the links of a list in the order of that list. */
    @Query("SELECT * FROM link_downloads ORDER BY created_at DESC")
    fun observeAll(): Flow<List<LinkDownloadEntity>>

    @Query("SELECT * FROM link_downloads WHERE source_key = :sourceKey LIMIT 1")
    suspend fun get(sourceKey: String): LinkDownloadEntity?

    @Query("SELECT attempt_id FROM link_downloads WHERE source_key = :sourceKey LIMIT 1")
    fun observeAttempt(sourceKey: String): Flow<String?>

    /** The rows of one imported list, in list order. See [LinkDownloadEntity.attemptId]. */
    @Query("SELECT * FROM link_downloads WHERE attempt_id LIKE :batchId || '-%' ORDER BY attempt_id")
    suspend fun getBatch(batchId: String): List<LinkDownloadEntity>

    @Query("SELECT * FROM link_downloads WHERE state = :state")
    suspend fun getByState(state: String): List<LinkDownloadEntity>

    /** The waiting song that was tried the longest ago, so that each gets its turn. */
    @Query("SELECT * FROM link_downloads WHERE state = 'waiting' ORDER BY updated_at ASC, created_at DESC LIMIT 1")
    suspend fun getLongestWaiting(): LinkDownloadEntity?

    /** Starts a new attempt at a waiting song. Returns 0 when it isn't waiting any more. */
    @Query(
        "UPDATE link_downloads SET attempt_id = :newAttemptId, state = 'queued' " +
            "WHERE source_key = :sourceKey AND attempt_id = :attemptId AND state = 'waiting'"
    )
    suspend fun claimWaiting(sourceKey: String, attemptId: String, newAttemptId: String): Int

    @Query(
        "UPDATE link_downloads SET state = :state, progress_percent = :progressPercent, " +
            "error_message = :errorMessage, updated_at = :updatedAt " +
            "WHERE source_key = :sourceKey AND attempt_id = :attemptId"
    )
    suspend fun updateState(
        sourceKey: String,
        attemptId: String,
        state: String,
        progressPercent: Int?,
        errorMessage: String?,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE link_downloads SET title = :title, artist = :artist " +
            "WHERE source_key = :sourceKey AND attempt_id = :attemptId"
    )
    suspend fun updateNames(sourceKey: String, attemptId: String, title: String, artist: String): Int

    @Query(
        "UPDATE link_downloads SET state = :state, progress_percent = NULL, error_message = NULL, " +
            "media_uri = :mediaUri, size_bytes = :sizeBytes, updated_at = :updatedAt " +
            "WHERE source_key = :sourceKey AND attempt_id = :attemptId"
    )
    suspend fun complete(
        sourceKey: String,
        attemptId: String,
        state: String,
        mediaUri: String,
        sizeBytes: Long,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM link_downloads WHERE source_key = :sourceKey")
    suspend fun delete(sourceKey: String)
}
