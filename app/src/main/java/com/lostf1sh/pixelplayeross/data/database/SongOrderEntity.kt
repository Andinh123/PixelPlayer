package com.lostf1sh.pixelplayeross.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Where the user put a song in the library's custom order. Kept apart from the songs themselves,
 * so that a rescan can't lose it. A song without a row hasn't been given a place yet.
 */
@Entity(tableName = "song_order")
data class SongOrderEntity(
    @PrimaryKey
    @ColumnInfo(name = "song_id") val songId: Long,
    val position: Int
)

/** When a song that came from a link was asked for. */
data class LinkedSongDate(
    @ColumnInfo(name = "media_uri") val mediaUri: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
) {
    /** The id MediaStore, and so the library, knows the song by. */
    val songId: Long? get() = mediaUri.substringAfterLast('/').toLongOrNull()
}

/**
 * [order] with [songId] moved to right after [afterId], or right before [beforeId] when there is
 * nothing above it. Null when neither neighbour says where that is.
 */
internal fun movedInOrder(order: List<Long>, songId: Long, afterId: Long?, beforeId: Long?): List<Long>? {
    if (songId !in order) return null
    val others = order - songId
    val index = afterId?.let(others::indexOf)?.takeIf { it >= 0 }?.plus(1)
        ?: beforeId?.let(others::indexOf)?.takeIf { it >= 0 }
        ?: return null
    return others.toMutableList().apply { add(index, songId) }
}
