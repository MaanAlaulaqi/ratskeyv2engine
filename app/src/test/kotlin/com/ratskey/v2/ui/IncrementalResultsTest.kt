package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class IncrementalResultsTest {
    @Test fun appendsBatchesWithoutReplacingEarlierResults() {
        val results = IncrementalResults<Int>(3)
        val first = results.next()!!
        assertEquals(0, first.offset)
        assertNull(results.next())
        assertTrue(results.accept(first, listOf(1, 2, 3)))
        val second = results.next()!!
        assertEquals(3, second.offset)
        assertTrue(results.accept(second, listOf(4, 5)))
        assertEquals(listOf(1, 2, 3, 4, 5), results.items)
        assertNull(results.next())
    }

    @Test fun resetDiscardsStaleResponsesAndRestartsAtZero() {
        val results = IncrementalResults<String>(2)
        val stale = results.next()!!
        results.reset()
        val fresh = results.next()!!
        assertFalse(results.accept(stale, listOf("old", "old")))
        assertEquals(0, fresh.offset)
        assertTrue(results.accept(fresh, listOf("new")))
        assertEquals(listOf("new"), results.items)
        assertNull(results.next())
    }

    @Test fun exactBatchBoundaryTerminatesAfterEmptyResponse() {
        val results = IncrementalResults<Int>(2)
        assertTrue(results.accept(results.next()!!, listOf(1, 2)))
        assertTrue(results.accept(results.next()!!, emptyList()))
        assertEquals(listOf(1, 2), results.items)
        assertNull(results.next())
    }
}
