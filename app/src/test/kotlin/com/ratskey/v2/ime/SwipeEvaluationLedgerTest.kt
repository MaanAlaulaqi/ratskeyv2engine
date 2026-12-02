package com.ratskey.v2.ime

import com.ratskey.engine.WordCandidate
import org.junit.Assert.*
import org.junit.Test

class SwipeEvaluationLedgerTest {
    private val words = listOf(WordCandidate("car", 10, 0), WordCandidate("cats", 9, 0))

    @Test fun absoluteOccurrencesAndEdits() {
        val ledger = SwipeEvaluationLedger(4)
        val a = ledger.add(0, "car", words, 1L)!!
        val b = ledger.add(4, "car", words, 1L)!!
        assertEquals(a, ledger.at(2))
        assertEquals(a, ledger.at(3))
        assertEquals(b, ledger.at(5))
        assertNull(ledger.at(8))
        ledger.edit(0, 0, 2) // UTF-16 supplementary character
        assertEquals(2, ledger.at(4)?.start)
        assertEquals(6, ledger.at(7)?.start)
        ledger.edit(3, 4, 0)
        assertNull(ledger.at(3))
        assertEquals(5, ledger.at(6)?.start)
    }

    @Test fun replacementsShiftOtherOccurrencesAndChangingRevisionClears() {
        val ledger = SwipeEvaluationLedger(4)
        val a = ledger.add(0, "car", words, 1L)!!
        ledger.add(4, "car", words, 1L)
        val next = ledger.replace(a, "cats")!!
        assertEquals("cats", next.word)
        assertTrue(next.corrected)
        assertEquals(5, ledger.at(6)?.start)
        assertNull(ledger.replace(a, "car"))
        ledger.clear()
        assertNull(ledger.at(2))
    }

    @Test fun boundsAndAdjacentWordRanges() {
        val ledger = SwipeEvaluationLedger(2)
        ledger.add(0, "car", words, 5L)
        ledger.add(4, "car", words, 5L)
        ledger.add(8, "car", words, 5L)
        assertNull(ledger.at(2))
        assertNotNull(ledger.at(7))
        ledger.edit(4, 7, 0)
        assertNull(ledger.at(4))
        assertNotNull(ledger.at(6))
    }
}
