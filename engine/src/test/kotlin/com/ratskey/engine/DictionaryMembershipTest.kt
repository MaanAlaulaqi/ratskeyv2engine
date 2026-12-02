package com.ratskey.engine

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class DictionaryMembershipTest {
    @Test
    fun exactMembershipUsesCanonicalUnicodeAndLanguageCaseWithoutFoldingAccents() {
        val engine = WordRecognitionEngine(
            RankedLexicon(listOf("cat", "café", "ÉTÉ", "مَرْحَبًا", ""), CharacterMapping.LATIN),
            LanguageRules(),
            RankedLexicon(listOf("Raccoonify", "Cafe\u0301té"), CharacterMapping.LATIN),
        )
        assertTrue(engine.containsWord("CAT"))
        assertTrue(engine.containsWord("Cafe\u0301"))
        assertTrue(engine.containsWord("été"))
        assertTrue(engine.containsWord("مَرْحَبًا"))
        assertTrue(engine.containsWord("raccoonify"))
        assertTrue(engine.containsWord("CAFÉTÉ"))
        assertFalse(engine.containsWord("cafe"))
        assertFalse(engine.containsWord("مرحبا"))
        assertFalse(engine.containsWord("Raccoon"))
        assertFalse(engine.containsWord(""))
    }

    @Test
    fun membershipIncludesLateEntriesOutsideAnyGestureCandidateLimit() {
        val words = List(5000) { "entry$it" } + "lateword"
        val lexicon = RankedLexicon(words, CharacterMapping.LATIN)
        assertTrue(WordRecognitionEngine(lexicon, LanguageRules()).containsWord("LATEWORD"))
        assertEquals(words.last(), lexicon.word(words.lastIndex))
    }

    @Test
    fun parserUnterminatedFinalSlotIsNotAWordAndLocaleIsExplicit() {
        val lexicon = RankedLexicon.read("cat\ndog".reader(), CharacterMapping.LATIN)
        assertTrue(lexicon.containsWord("cat"))
        assertFalse(lexicon.containsWord("dog"))
        val turkish = RankedLexicon(listOf("Işık"), CharacterMapping.LATIN, Locale.forLanguageTag("tr"))
        assertTrue(turkish.containsWord("ışık"))
        assertFalse(turkish.containsWord("işik"))
    }

    @Test
    fun personalWordValidationAllowsUnicodeLettersAndMarksButRejectsOtherContent() {
        for (word in listOf("Raccoonify", "cafe\u0301", "مَرْحَبًا", "l'amour", "𐐀")) {
            assertTrue(word, DictionaryWordKey.isValid(word))
        }
        for (word in listOf("", "two words", "name@example.org", "123", "\u0301", "a\n", "x".repeat(65))) {
            assertFalse(word, DictionaryWordKey.isValid(word))
        }
    }
    @Test
    fun explicitSaveRequiresAllLettersToBeGestureMappableWithinMatcherLimit() {
        val mapping = CharacterMapping.LATIN
        assertTrue(DictionaryWordKey.isSwipeable("Cafe\u0301", mapping))
        assertTrue(DictionaryWordKey.isSwipeable("l'amour", mapping))
        assertFalse(DictionaryWordKey.isSwipeable("abc𐐀", mapping))
        assertFalse(DictionaryWordKey.isSwipeable("a".repeat(32), mapping))
        assertTrue(DictionaryWordKey.isSwipeable("a".repeat(31), mapping))
    }
}
