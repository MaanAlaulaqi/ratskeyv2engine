package com.ratskey.v2.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackpadBufferTest {
    @Test
    fun clampsAndReversesImmediately() {
        val buffer = TrackpadBuffer("hello", 10, 15)
        assertEquals(15, buffer.move(100, 0))
        assertEquals(14, buffer.move(-1, 0))
        assertEquals(10, buffer.move(-100, 0))
        assertEquals(11, buffer.move(1, 0))
    }

    @Test
    fun movesAcrossGraphemesNotUtf16Units() {
        val text = "ae\u0301👩‍💻b"
        val buffer = TrackpadBuffer(text, 0, text.length)
        assertEquals(text.length - 1, buffer.move(-1, 0))
        assertEquals(3, buffer.move(-1, 0))
        assertEquals(1, buffer.move(-1, 0))
        assertEquals(0, buffer.move(-1, 0))
    }

    @Test
    fun verticalMovementPreservesPreferredColumn() {
        val buffer = TrackpadBuffer("abcd\nx\nabcdef", 0, 3)
        assertEquals(6, buffer.move(0, 1))
        assertEquals(10, buffer.move(0, 1))
        assertEquals(6, buffer.move(0, -1))
        assertEquals(3, buffer.move(0, -1))
    }
}
