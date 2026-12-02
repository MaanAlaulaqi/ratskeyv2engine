package com.ratskey.v2.ime

import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences
import org.junit.Assert.*
import org.junit.Test

class AdaptiveSwipeLearningTest {
    private val raw = listOf(WordCandidate("car", 1000, 0), WordCandidate("cat", 850, 1))

    private class Backend : AdaptiveWordPreferences {
        val records = mutableListOf<Triple<String, String, Boolean>>()
        var ranked = 0
        override var resetRevision = 0L
        override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> {
            ranked++
            return candidates.reversed()
        }
        override fun record(language: String, word: String, explicit: Boolean) {
            records += Triple(language, word, explicit)
        }
    }

    @Test
    fun shownWordsAreNotLearnedAndExplicitChoiceIsDeferredUntilVerifiedAcceptance() {
        val backend = Backend()
        val learning = AdaptiveSwipeLearning(backend)
        assertEquals(raw.reversed(), learning.rank("en", raw, true))
        learning.start("en", "car", true)
        learning.choose("en", "car", "cat", true)
        assertTrue(backend.records.isEmpty())
        learning.finish("en", "cat", true)
        learning.finish("en", "cat", true)
        assertEquals(listOf(Triple("en", "cat", true)), backend.records)
    }

    @Test
    fun defaultAcceptancesAreRecordedOnceAndFailedOrCancelledChoicesAreIgnored() {
        val backend = Backend()
        val learning = AdaptiveSwipeLearning(backend)
        learning.start("en", "car", true)
        learning.finish("en", "car", true)
        learning.start("en", "cat", true)
        learning.choose("en", "cat", "car", false)
        learning.finish("en", "car", true)
        learning.start("en", "cat", true)
        learning.cancel()
        learning.finish("en", "cat", true)
        learning.start("en", "cat", false)
        learning.finish("en", "cat", true)
        assertEquals(listOf(Triple("en", "car", false)), backend.records)
    }

    @Test
    fun disabledAndProtectedSessionsNeitherRankNorLearnAndReenableDoesNotRevivePending() {
        val backend = Backend()
        val learning = AdaptiveSwipeLearning(backend)
        assertSame(raw, learning.rank("en", raw, false))
        learning.start("en", "cat", true)
        learning.setEnabled(false)
        assertSame(raw, learning.rank("en", raw, true))
        learning.setEnabled(true)
        learning.finish("en", "cat", true)
        learning.start("en", "cat", false)
        learning.finish("en", "cat", true)
        learning.start("en", "cat", true)
        learning.finish("en", "cat", false)
        assertTrue(backend.records.isEmpty())
        assertEquals(0, backend.ranked)
    }

    @Test
    fun mismatchedWordLanguageOrStaleSelectionDoesNotLearn() {
        val backend = Backend()
        val learning = AdaptiveSwipeLearning(backend)
        learning.start("en", "cat", true)
        learning.finish("en", "car", true)
        learning.start("en", "cat", true)
        learning.finish("fr", "cat", true)
        learning.choose("en", "cat", "car", true)
        learning.finish("en", "car", true)
        assertTrue(backend.records.isEmpty())
    }

    @Test
    fun noInjectedBackendIsAnExactNoOp() {
        val learning = AdaptiveSwipeLearning(null)
        assertSame(raw, learning.rank("en", raw, true))
        learning.start("en", "cat", true)
        assertFalse(learning.pending)
        learning.finish("en", "cat", true)
    }
    @Test
    fun resetGenerationInvalidatesPendingEvenBeforeSessionReceivesNotification() {
        val backend = Backend()
        val learning = AdaptiveSwipeLearning(backend)
        learning.start("en", "cat", true)
        backend.resetRevision++
        assertFalse(learning.pending)
        learning.finish("en", "cat", true)
        assertTrue(backend.records.isEmpty())
        learning.start("en", "cat", true)
        learning.finish("en", "cat", true)
        assertEquals(listOf(Triple("en", "cat", false)), backend.records)
    }
}
