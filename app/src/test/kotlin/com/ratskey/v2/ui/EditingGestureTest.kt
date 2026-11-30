package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class EditingGestureTest {
    @Test
    fun punctuationMatchesOriginalDirections() {
        assertEquals(',', EditingGestures.punctuation(-50f, 0f, 40f))
        assertEquals('\'', EditingGestures.punctuation(-50f, -50f, 40f))
        assertEquals('?', EditingGestures.punctuation(0f, -50f, 40f))
        assertEquals('"', EditingGestures.punctuation(50f, -50f, 40f))
        assertEquals('!', EditingGestures.punctuation(50f, 0f, 40f))
        assertEquals('.', EditingGestures.punctuation(1f, 1f, 40f))
        assertEquals('.', EditingGestures.punctuation(0f, 50f, 40f))
    }

    @Test
    fun backspaceOnlyRecognizesHorizontalFlicks() {
        assertTrue(EditingGestures.deletesWord(-50f, 0f, 40f))
        assertTrue(EditingGestures.deletesWord(50f, 0f, 40f))
        assertFalse(EditingGestures.deletesWord(-2f, 0f, 40f))
        assertFalse(EditingGestures.deletesWord(-50f, -50f, 40f))
    }
}
