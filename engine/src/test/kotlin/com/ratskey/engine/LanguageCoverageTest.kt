package com.ratskey.engine

import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class LanguageCoverageTest {
    @Test
    fun hungarianLexiconIsPopulatedAndAccentsAreMappable() {
        val path = File("../app/src/main/assets/dictionaries/hu_frequency.dic")
        assertTrue("Hungarian dictionary must exist", path.isFile)
        val words = path.readLines()
        assertTrue(words.size >= 40000)
        assertTrue(words.containsAll(listOf("szia", "köszönöm", "szeretlek", "ő", "magyar")))
        assertEquals(
            "aeiooouuu",
            String(CharacterMapping.LATIN.encode("áéíóöőúüű"), Charsets.US_ASCII),
        )
    }

    @Test
    fun syntheticFinalTapCanMatchAnExactAccentedWord() {
        val geometry =
            KeyboardGeometry(
                listOf(KeyGeometry('a', 0, 0, 100, 100), KeyGeometry('e', 100, 0, 100, 100))
            )
        val mapping = CharacterMapping.LATIN
        val traces =
            "áé"
                .mapIndexed { i, c ->
                    WordRecognitionEngine.typedTrace(100L + i * 30, geometry, c, mapping)!!
                }
        val engine = WordRecognitionEngine(RankedLexicon(listOf("áé"), mapping), LanguageRules())
        assertEquals("áé", engine.correct(traces, geometry, "áé").candidates.first().word)
    }

    @Test
    fun frenchLigaturesMapToTheirPhysicalBaseKeysWithoutChangingLegacyLatin() {
        val mapping =
            CharacterMapping.LATIN.withAliases(
                mapOf('œ' to 'o', 'Œ' to 'o', 'æ' to 'a', 'Æ' to 'a')
            )
        assertEquals("cour", String(mapping.encode("cœur"), Charsets.US_ASCII))
        assertEquals("o", String(mapping.encode("Œ"), Charsets.US_ASCII))
        assertNull(CharacterMapping.LATIN.token('œ'))
    }

    @Test
    fun languageCaseDoesNotDependOnPhoneLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"))
            val key = KeyGeometry('i', 0, 0, 100, 100, true, true, true, true)
            val geometry = KeyboardGeometry(listOf(key))
            val trace =
                TraceBuilder(1, 100, geometry, true)
                    .apply { acquire(50f, 50f, 100, false) }
                    .finish(150, true)
            val engine =
                WordRecognitionEngine(
                    RankedLexicon(listOf("i"), CharacterMapping.LATIN),
                    LanguageRules(locale = Locale.ENGLISH),
                )
            assertEquals("I", engine.analyze(listOf(trace)).candidates.first().word)
        } finally {
            Locale.setDefault(original)
        }
    }
}
