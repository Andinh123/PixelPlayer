package com.lostf1sh.pixelplayeross.data.database

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SongOrderTest {

    private val order = listOf(1L, 2L, 3L, 4L, 5L)

    @Test
    fun `a song moves down, up and to the top`() {
        assertEquals(listOf(2L, 3L, 4L, 1L, 5L), movedInOrder(order, 1L, afterId = 4L, beforeId = 5L))
        assertEquals(listOf(1L, 5L, 2L, 3L, 4L), movedInOrder(order, 5L, afterId = 1L, beforeId = 2L))
        assertEquals(listOf(4L, 1L, 2L, 3L, 5L), movedInOrder(order, 4L, afterId = null, beforeId = 1L))
    }

    @Test
    fun `songs hidden by a filter stay where they are`() {
        // Only 1, 3 and 5 are shown, and 5 is dropped between 1 and 3.
        assertEquals(listOf(1L, 5L, 2L, 3L, 4L), movedInOrder(order, 5L, afterId = 1L, beforeId = 3L))
    }

    @Test
    fun `nothing moves without a known song and neighbour`() {
        assertNull(movedInOrder(order, 9L, afterId = 1L, beforeId = 2L))
        assertNull(movedInOrder(order, 1L, afterId = null, beforeId = null))
        assertNull(movedInOrder(order, 1L, afterId = 9L, beforeId = null))
    }

    @Test
    fun `a saved download is recognised by its MediaStore id`() {
        assertEquals(42L, LinkedSongDate("content://media/external_primary/audio/media/42", 1L).songId)
        assertNull(LinkedSongDate("content://media/nonsense", 1L).songId)
    }
}
