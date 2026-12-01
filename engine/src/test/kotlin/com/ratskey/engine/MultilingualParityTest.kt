package com.ratskey.engine

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MultilingualParityTest {
    private val latinRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val arabicRows = listOf("ABCDEFGHIJ", "qwertyuiop1", "asdfghjkl23", "bxcz564m7vK")
    private val arabicTokens =
        "xhhch5hf6je1povbzmsawq37uy______tr2glki45d______________________________________h"

    private fun geometry(rows: List<String>) =
        KeyboardGeometry(
            rows.flatMapIndexed { row, chars ->
                chars.mapIndexed { column, c ->
                    KeyGeometry(
                        c,
                        column * 50,
                        row * 50,
                        50,
                        50,
                        column == 0,
                        column == chars.lastIndex,
                        row == 0,
                        row == rows.lastIndex,
                    )
                }
            }
        )

    @Test
    fun allBundledDictionariesMatchTheirLegacyRankedOutputs() {
        val cases =
            mapOf(
                "en_100k" to listOf("the", "and", "cat", "well", "hello"),
                "de_100k" to listOf("der", "die", "und", "für", "gut"),
                "fr_150k" to listOf("je", "vous", "pas", "été", "merci"),
                "es_150k" to listOf("que", "los", "por", "más", "hola"),
                "it_100k" to listOf("che", "non", "per", "più", "ciao"),
                "ar_frequency" to listOf("من", "في", "هذا", "كان", "على"),
                "hu_frequency" to listOf("szia", "és", "magyar", "köszönöm", "jó"),
            )
        for ((filename, words) in cases) {
            val arabic = filename.startsWith("ar")
            val mapping =
                if (arabic) CharacterMapping.custom(1569, arabicTokens) else CharacterMapping.LATIN
            val rows =
                when {
                    arabic -> arabicRows
                    filename.startsWith("de") || filename.startsWith("hu") ->
                        listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")
                    filename.startsWith("fr") -> listOf("azertyuiop", "qsdfghjklm", "wxcvbn")
                    else -> latinRows
                }
            val geometry = geometry(rows)
            val referenceGeometry =
                ReferenceKeyboard(geometry.keys.map { ReferenceKeyboard.Key(it) })
            val rules = LanguageRules(mapping)
            val config =
                if (arabic) ReferenceConfig(mapping, emptyMap(), 1569, arabicTokens)
                else ReferenceConfig(mapping, emptyMap())
            val file = File("../app/src/main/assets/dictionaries/$filename.dic")
            val original = file.inputStream().use { LegacyEngine(ReferenceContext(), it, config) }
            val modern = WordRecognitionEngine(RankedLexicon.read(file.reader(), mapping), rules)
            var successful = 0
            for (word in words) {
                val tokens = mapping.encode(word).map { it.toInt().toChar() }
                // Two fingers interleave letters. Include a single-finger trace variant too.
                val groups =
                    listOf(
                        tokens,
                        tokens.filterIndexed { index, _ -> index % 2 == 0 },
                        tokens.filterIndexed { index, _ -> index % 2 == 1 },
                    )
                for (traces in listOf(listOf(groups[0]), listOf(groups[1], groups[2]))) {
                    val oldInputs = mutableListOf<LegacyTrace>()
                    val newInputs = mutableListOf<GestureTrace>()
                    for ((tag, letters) in traces.withIndex()) {
                        if (letters.isEmpty()) continue
                        val start = 100L + tag * 20
                        val end = 400L + tag * 10
                        val old = LegacyTrace(tag, start, referenceGeometry, false, false)
                        val new = TraceBuilder(tag, start, geometry)
                        for ((index, c) in letters.withIndex()) {
                            val key = geometry.key(c) ?: error("Missing token $c")
                            val x = (key.x + key.width / 2).toFloat()
                            val y = (key.y + key.height / 2).toFloat()
                            val time = start + (end - start) * index / maxOf(1, letters.lastIndex)
                            old.acquire(x, y, time, false)
                            new.acquire(x, y, time, false)
                        }
                        old.endTrace(end, false, false)
                        oldInputs.add(old)
                        newInputs.add(new.finish(end))
                    }
                    val expected =
                        original.ranked(oldInputs, config, false).orEmpty().map {
                            WordCandidate(it.word, it.score, it.index)
                        }
                    val actual = modern.analyze(newInputs).candidates
                    assertEquals("$filename $word $traces", expected, actual)
                    if (expected.isNotEmpty()) successful++
                }
            }
            assertTrue("$filename had no successful fixtures", successful > 0)
        }
    }

    @Test
    fun normalizationMatchesReferenceTableIncludingAccentsAndArabicVariants() {
        val arabicMapping = CharacterMapping.custom(1569, arabicTokens)
        val sample = "AÀÉŒñßİ café français 123 - العربية أإآٱ"
        for ((mapping, config) in
            listOf(
                CharacterMapping.LATIN to ReferenceConfig(CharacterMapping.LATIN, emptyMap()),
                arabicMapping to ReferenceConfig(arabicMapping, emptyMap(), 1569, arabicTokens),
            )) {
            val dictionary = ReferenceDict("test\n".byteInputStream(), config)
            assertEquals(
                dictionary.mapWord(sample),
                String(mapping.encode(sample), Charsets.US_ASCII),
            )
        }
    }

    @Test
    fun unterminatedLegacyFinalEntryRetainsItsRankButCannotMatch() {
        val lexicon = RankedLexicon.read("cat\ndog".reader(), CharacterMapping.LATIN)
        assertEquals(2, lexicon.size)
        assertEquals("cat", lexicon.word(0))
        assertEquals("", lexicon.word(1))
    }
}
