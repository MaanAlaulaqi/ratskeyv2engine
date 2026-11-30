package com.ratskey.engine

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class RecognitionParityTest {
    private val geometry =
        KeyboardGeometry(
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").flatMapIndexed { row, letters ->
                letters.mapIndexed { col, char ->
                    KeyGeometry(
                        char,
                        col * 50 + row * 15,
                        row * 50,
                        50,
                        50,
                        col == 0,
                        col == letters.lastIndex,
                        row == 0,
                        row == 2,
                    )
                }
            }
        )
    private val referenceGeometry =
        ReferenceKeyboard(geometry.keys.map { ReferenceKeyboard.Key(it) })
    private val rules = LanguageRules(prefixes = mapOf('a' to "a ", 'i' to "I "))

    private fun pair(
        tag: Int,
        start: Long,
        end: Long,
        letters: String,
        capital: Boolean = false,
    ): Pair<LegacyTrace, GestureTrace> {
        val old = LegacyTrace(tag, start, referenceGeometry, capital, false)
        val new = TraceBuilder(tag, start, geometry, capital)
        letters.forEachIndexed { i, c ->
            val key = geometry.key(c)!!
            val x = (key.x + key.width / 2).toFloat()
            val y = (key.y + key.height / 2).toFloat()
            val time = start + (end - start) * i / maxOf(letters.lastIndex, 1)
            old.acquire(x, y, time, false)
            new.acquire(x, y, time, false)
        }
        old.endTrace(end, false, capital)
        return old to new.finish(end, capitalEnd = capital)
    }

    @Test
    fun personalDictionaryUsesSameRankOffsetAndMergeOrdering() {
        val words = listOf("cat", "cart", "cut", "coat", "car", "act")
        val personal = listOf("catt", "cat", "cast")
        val config = ReferenceConfig(rules.mapping, rules.prefixes)
        val old =
            LegacyEngine(
                ReferenceContext(),
                (words.joinToString("\n") + "\n").byteInputStream(),
                config,
            )
        old.setPersonalWordsForTest(personal, config)
        val modern =
            WordRecognitionEngine(
                RankedLexicon(words, rules.mapping),
                rules,
                RankedLexicon(personal, rules.mapping),
            )
        val paths = listOf(pair(0, 100, 300, "ct"), pair(1, 125, 200, "a"))
        val expected =
            old.ranked(paths.map { it.first }.toMutableList(), config, false).orEmpty().map {
                WordCandidate(it.word, it.score, it.index)
            }
        assertEquals(expected, modern.analyze(paths.map { it.second }).candidates)
        assertTrue(expected.isNotEmpty())
    }

    @Test
    fun fullEnglishDictionaryProducesSameRankedCandidateLists() {
        val dictionary = File("../app/src/main/assets/dictionaries/en_100k.dic")
        val old =
            dictionary.inputStream().use {
                LegacyEngine(ReferenceContext(), it, ReferenceConfig(rules.mapping, rules.prefixes))
            }
        val new =
            WordRecognitionEngine(RankedLexicon.read(dictionary.reader(), rules.mapping), rules)
        val cases =
            listOf(
                listOf(pair(0, 100, 200, "cat")),
                listOf(pair(0, 100, 200, "ct"), pair(1, 120, 180, "a")),
                listOf(pair(0, 100, 300, "helo"), pair(1, 145, 200, "l")),
                listOf(pair(0, 100, 150, "i"), pair(1, 200, 350, "love")),
                listOf(pair(0, 100, 130, "d"), pair(1, 180, 350, "oing")),
                listOf(pair(0, 100, 130, "i"), pair(1, 140, 170, "t"), pair(2, 200, 400, "works")),
                listOf(pair(0, 100, 220, "th", true), pair(1, 115, 210, "e", true)),
                listOf(pair(0, 100, 130, "t"), pair(1, 140, 170, "e"), pair(2, 180, 210, "h")),
            )
        var nonEmpty = 0
        for (case in cases) {
            val previous =
                old.ranked(
                    case.map { it.first }.toMutableList(),
                    ReferenceConfig(rules.mapping, rules.prefixes),
                    false,
                )
            val modern = new.analyze(case.map { it.second })
            val expected =
                previous.orEmpty().take(16).map { WordCandidate(it.word, it.score, it.index) }
            assertEquals(expected, modern.candidates)
            if (expected.isNotEmpty()) nonEmpty++
        }
        assertTrue("Fixtures must exercise successful recognition", nonEmpty >= 4)
        val taps = listOf(pair(0, 100, 125, "t"), pair(1, 140, 165, "e"), pair(2, 180, 205, "h"))
        val previous =
            old.correctedRanked(
                taps.map { it.first }.toMutableList(),
                ReferenceConfig(rules.mapping, rules.prefixes),
                referenceGeometry,
                "teh",
                "",
            )
        val modern = new.correct(taps.map { it.second }, geometry, "teh")
        assertEquals(
            previous.orEmpty().take(16).map { WordCandidate(it.word, it.score, it.index) },
            modern.candidates,
        )
        assertEquals(old.wordFound, modern.wordFound)
    }
}
