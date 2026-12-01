package com.ratskey.v2.ui

import com.ratskey.v2.data.SymbolSearchRanking
import org.junit.Assert.*
import org.junit.Test

class SymbolSearchRankingTest {
    @Test fun exactKeywordAndNameOutrankAccidentalSubstring() {
        val cat = SymbolSearchRanking.Index("🐱", "cat face", "animal | cat | kitten")
        val woozy = SymbolSearchRanking.Index("🥴", "woozy face", "drunk | intoxicated")
        val words = SymbolSearchRanking.terms("cat")
        assertTrue(cat.score("cat", words)!! < woozy.score("cat", words)!!)
        assertEquals(0, cat.score("🐱", listOf("🐱")))
        assertNull(cat.score("dog", listOf("dog")))
    }
}
