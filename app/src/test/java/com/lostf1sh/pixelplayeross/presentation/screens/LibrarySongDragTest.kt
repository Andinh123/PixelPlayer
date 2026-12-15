package com.lostf1sh.pixelplayeross.presentation.screens

import com.lostf1sh.pixelplayeross.data.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibrarySongDragTest {

    private val loaded = listOf("a", "b", "c", "d", "e")

    private fun drag(from: Int, to: Int) = LibrarySongDrag(Song.emptySong().copy(id = loaded[from]), from, to)

    private fun LibrarySongDrag.shown() = loaded.indices.map { loaded[sourceIndex(it)] }

    @Test
    fun `every song is shown once, in the order being dragged into`() {
        assertEquals(listOf("b", "c", "d", "a", "e"), drag(0, 3).shown())
        assertEquals(listOf("a", "e", "b", "c", "d"), drag(4, 1).shown())
        assertEquals(loaded, drag(2, 2).shown())
    }

    @Test
    fun `it gives way once the saved order is loaded`() {
        val drag = drag(0, 3)
        assertTrue(drag.appliesTo(loaded::getOrNull))
        assertFalse(drag.appliesTo(drag.shown()::getOrNull))
    }

    @Test
    fun `it gives way to the saved order even when the start is no longer loaded`() {
        val drag = drag(0, 3)
        assertTrue(drag.appliesTo { if (it == 0) null else loaded[it] })
        assertFalse(drag.appliesTo { if (it == 0) null else drag.shown()[it] })
    }

    @Test
    fun `it gives way when a new song shifts the list`() {
        assertFalse(drag(1, 3).appliesTo((listOf("new") + loaded)::getOrNull))
    }
}
