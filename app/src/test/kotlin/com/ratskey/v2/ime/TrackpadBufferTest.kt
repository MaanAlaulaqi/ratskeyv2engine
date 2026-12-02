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
    fun wrappedLinesRemainAvailableForVerticalEdgeSteps() {
        val buffer = TrackpadBuffer("abcdefghijklmno", 10, 12)
        buffer.addVisualLines(listOf(10, 15, 20), 10, 23)
        assertEquals(17, buffer.move(0, 1))
        assertEquals(22, buffer.edge(0, 1))
        assertEquals(23, buffer.edge(0, 1))
        assertEquals(24, buffer.edge(0, 1))
        assertEquals(25, buffer.edge(0, 1))
        assertEquals(25, buffer.edge(0, 1))
        assertEquals(19, buffer.edge(0, -1))
    }

    @Test
    fun partialWrappedBoundsNeverSkipUnmeasuredRowsToFarHardBreak() {
        val text = "a".repeat(30) + "\n" + "b".repeat(30) + "\n" + "c".repeat(30)
        val buffer = TrackpadBuffer(text, 0, 42)
        buffer.addVisualLines(listOf(35, 40), 35, 45)
        assertEquals(43, buffer.edge(0, 1))
        assertEquals(44, buffer.edge(0, 1))
        assertEquals(45, buffer.edge(0, 1))
        buffer.jump(37)
        assertEquals(36, buffer.edge(0, -1))
        assertEquals(35, buffer.edge(0, -1))
        assertEquals(34, buffer.edge(0, -1))
    }

    @Test
    fun aSingleLineDoesNotInventVerticalNavigation() {
        val buffer = TrackpadBuffer("abcdefgh", 0, 4)
        buffer.addVisualLines(listOf(0), 0, 8)
        assertEquals(4, buffer.edge(0, 1))
        assertEquals(4, buffer.edge(0, -1))
        val clipped = TrackpadBuffer("abcdefgh", 0, 4)
        clipped.addVisualLines(listOf(0), 0, 6)
        assertEquals(4, clipped.edge(0, 1))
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
