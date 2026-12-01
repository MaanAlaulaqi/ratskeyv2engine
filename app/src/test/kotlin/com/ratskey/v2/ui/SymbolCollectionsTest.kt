package com.ratskey.v2.ui

import com.ratskey.v2.data.EmoteCatalog
import com.ratskey.v2.data.SymbolEntry
import com.ratskey.v2.data.SymbolUsageHistory
import org.junit.Assert.*
import org.junit.Test

class SymbolCollectionsTest {
    @Test
    fun emotesMatchBothTextAndDescriptionsAndKeepCustomEntries() {
        val custom = setOf("special-test", "(◕‿◕)")
        val all = EmoteCatalog.entries("", custom)
        assertTrue(all.size > 25)
        assertEquals(1, all.count { it.text == "(◕‿◕)" })
        assertEquals("special-test", EmoteCatalog.entries("SPECIAL", custom).single().text)
        assertTrue(EmoteCatalog.entries("happy face", custom).any { it.text == "(◕‿◕)" })
        assertTrue(EmoteCatalog.entries("shrug", custom).isNotEmpty())
    }

    @Test
    fun explicitSelectionsAreUniqueAndRecencyAndFrequencyDiffer() {
        val first = SymbolEntry("😀", "grinning face")
        val second = SymbolEntry("🐈", "cat")
        var history = SymbolUsageHistory.record(emptyList(), first)
        history = SymbolUsageHistory.record(history, first)
        history = SymbolUsageHistory.record(history, second)
        assertEquals(listOf(second, first), history.map { it.entry })
        assertEquals(listOf(first, second), SymbolUsageHistory.frequentlyUsed(history))
        assertEquals(2, history.last().count)
    }

    @Test
    fun historyRemainsBoundedAndRejectsEmptyValues() {
        var history = SymbolUsageHistory.record(emptyList(), SymbolEntry("", "empty"))
        assertTrue(history.isEmpty())
        for (i in 0..150) {
            history = SymbolUsageHistory.record(history, SymbolEntry("symbol $i", "description"))
        }
        assertEquals(SymbolUsageHistory.LIMIT, history.size)
        assertEquals("symbol 150", history.first().entry.text)
        assertEquals("symbol 91", history.last().entry.text)
    }
}
