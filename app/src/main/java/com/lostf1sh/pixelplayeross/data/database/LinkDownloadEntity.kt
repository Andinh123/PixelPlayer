package com.lostf1sh.pixelplayeross.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A track fetched from a web link. The finished file is an ordinary library song in the device's
 * Music folder; this row only remembers where it came from, so the same link isn't fetched twice.
 */
@Entity(tableName = "link_downloads")
data class LinkDownloadEntity(
    /** See [com.lostf1sh.pixelplayeross.data.download.SharedLink.sourceKey]. */
    @PrimaryKey
    @ColumnInfo(name = "source_key") val sourceKey: String,
    /**
     * Changes with every new attempt, so a worker that was replaced can't touch the row. Links that
     * were queued together as a list have "<batch id>-<place in the list>" here.
     */
    @ColumnInfo(name = "attempt_id") val attemptId: String,
    val url: String,
    val title: String?,
    val artist: String?,
    val format: String,
    val quality: String,
    val state: String,
    @ColumnInfo(name = "progress_percent") val progressPercent: Int? = null,
    /** MediaStore uri of the saved file. Survives a new attempt until that one replaces the file. */
    @ColumnInfo(name = "media_uri") val mediaUri: String? = null,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long = 0L,
    @ColumnInfo(name = "error_message") val errorMessage: String? = null,
    /**
     * When the link was asked for, which the library takes for the date the song was added. Each
     * line of a list is a millisecond older than the one above it, so newest first is list order.
     */
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
