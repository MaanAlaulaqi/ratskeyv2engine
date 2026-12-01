package com.ratskey.v2.ime

import org.junit.Assert.*
import org.junit.Test

class KeyAlternatesTest {
    @Test
    fun defaultLatinKeysHaveAccents() {
        assertTrue(
            KeyAlternates.choices('a'.code, emptyList(), false)
                .containsAll(listOf("á", "à", "ä", "ã", "å"))
        )
        assertTrue(
            KeyAlternates.choices('i'.code, emptyList(), false)
                .containsAll(listOf("í", "ï", "ı", "ī"))
        )
    }

    @Test
    fun layoutAlternatesArePreservedAndDeduplicated() {
        val values = KeyAlternates.choices('e'.code, listOf('é'.code, '€'.code), false)
        assertEquals("é", values.first())
        assertTrue("€" in values)
        assertEquals(values.distinct(), values)
    }

    @Test
    fun overridesKeepLanguageSpecificAlternates() {
        assertEquals("ä", KeyAlternates.choices('a'.code, emptyList(), false, "de").first())
        assertEquals("ñ", KeyAlternates.choices('n'.code, emptyList(), false, "es").first())
        assertEquals("è", KeyAlternates.choices('e'.code, emptyList(), false, "fr").first())
        assertTrue(
            KeyAlternates.choices('u'.code, emptyList(), false, "hu")
                .take(3)
                .containsAll(listOf("ú", "ü", "ű"))
        )
        assertEquals("è", KeyAlternates.choices('e'.code, emptyList(), false, "it").first())
    }

    @Test
    fun ArabicMarksUseVisibleLabelButNotAlteredOutput() {
        val mark = KeyAlternates.choices('ض'.code, emptyList(), true).first()
        assertEquals("َ", mark)
        assertEquals("◌َ", KeyAlternates.label(mark))
        assertEquals("أ", KeyAlternates.choices('ا'.code, emptyList(), true).first())
    }

    @Test
    fun symbolsAndShiftKeepLiteralAlternates() {
        assertEquals(listOf("!"), KeyAlternates.choices('1'.code, listOf('!'.code), false))
        assertEquals("É", KeyAlternates.output("é", true))
        assertEquals("", KeyAlternates.choices(-5, emptyList(), false).joinToString())
    }
}
