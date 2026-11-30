package com.ratskey.v2.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class WordDeletionTest {
    @Test
    fun wordDeletionKeepsEarlierTextAndHandlesCursorInsideWord() {
        assertEquals(4 to 0, WordDeletion.lengths("hello cat ", "", emptySet(), true))
        assertEquals(2 to 3, WordDeletion.lengths("hello wo", "rld!", emptySet(), true))
        assertEquals(5 to 0, WordDeletion.lengths("hello world", "", emptySet(), false))
        assertEquals(4 to 0, WordDeletion.lengths("a 123!", "", emptySet(), true))
        assertEquals(5 to 0, WordDeletion.lengths("a cafe\u0301", "", emptySet(), true))
        assertEquals(0 to 0, WordDeletion.lengths("!? ", "", emptySet(), true))
        assertEquals(5 to 0, WordDeletion.lengths("a don't", "", setOf('\''), true))
    }
}
