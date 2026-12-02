package com.ratskey.engine

import org.junit.Assert.*
import org.junit.Test

class AdaptiveRecognitionFixtureTest {
    private fun geometry(rows: List<String>) =
        KeyboardGeometry(rows.flatMapIndexed { row, letters ->
            letters.mapIndexed { col, letter ->
                KeyGeometry(letter, col * 50, row * 50, 50, 50, col == 0,
                    col == letters.lastIndex, row == 0, row == rows.lastIndex)
            }
        })

    private fun trace(
        keyboard: KeyboardGeometry,
        tag: Int,
        start: Long,
        end: Long,
        letters: String,
        lastXOffset: Int = 0,
    ): GestureTrace =
        TraceBuilder(tag, start, keyboard).let { builder ->
            letters.forEachIndexed { index, letter ->
                val key = keyboard.key(letter)!!
                val offset = if (index == letters.lastIndex) lastXOffset else 0
                builder.acquire(
                    (key.x + key.width / 2 + offset).toFloat(),
                    (key.y + key.height / 2).toFloat(),
                    start + (end - start) * index / maxOf(letters.lastIndex, 1),
                    false,
                )
            }
            builder.finish(end)
        }

    @Test
    fun ambiguousSingleAndConcurrentGesturesPreserveRawRankingsAndPermitBoundedAdaptation() {
        val keyboard = geometry(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"))
        val rules = LanguageRules()
        val engine = WordRecognitionEngine(
            RankedLexicon(listOf("car", "cat", "cart", "cast", "cut", "catt"), rules.mapping),
            rules,
        )
        val single = listOf(trace(keyboard, 1, 100, 400, "car", 30))
        val concurrent = listOf(
            trace(keyboard, 1, 100, 400, "cr", 30),
            trace(keyboard, 2, 140, 250, "a"),
        )
        val baseline = listOf(
            listOf(
                WordCandidate("car", 49948000, 0),
                WordCandidate("cat", 46627025, 1),
                WordCandidate("catt", 22333997, 5),
                WordCandidate("cart", 18079573, 2),
                WordCandidate("cast", 14238124, 3),
            ),
            listOf(
                WordCandidate("car", 49948000, 0),
                WordCandidate("cat", 46627025, 1),
                WordCandidate("catt", 22333997, 5),
                WordCandidate("cart", 17264807, 2),
            ),
        )
        val now = 1_800_000_000_000L
        val model = AdaptiveWordModel()
        for ((traces, expected) in listOf(single, concurrent).zip(baseline)) {
            val actual = engine.analyze(traces).candidates
            assertEquals(expected, actual)
            assertSame(actual, AdaptiveWordRanker.rank(actual, "en", model, now))
        }
        repeat(5) { model.record("en", "cat", true, now) }
        for ((traces, expected) in listOf(single, concurrent).zip(baseline)) {
            val raw = engine.analyze(traces).candidates
            val ranked = AdaptiveWordRanker.rank(raw, "en", model, now)
            assertEquals("cat", ranked.first().word)
            assertEquals(expected.toSet(), ranked.toSet())
            assertEquals(expected, engine.analyze(traces).candidates)
        }
        val clear = engine.analyze(listOf(trace(keyboard, 1, 100, 400, "car"))).candidates
        assertEquals(WordCandidate("car", 99999000, 0), clear.first())
        assertEquals("car", AdaptiveWordRanker.rank(clear, "en", model, now).first().word)
    }

    @Test
    fun arabicBaselineAndLanguageIsolation() {
        val mapping = CharacterMapping.custom(
            1569, "xhhch5hf6je1povbzmsawq37uy______tr2glki45d______________________________________h",
        )
        val keyboard = geometry(listOf("ABCDEFGHIJ", "qwertyuiop1", "asdfghjkl23", "bxcz564m7vK"))
        val engine = WordRecognitionEngine(RankedLexicon(listOf("من", "ما", "مع", "في"), mapping), LanguageRules(mapping))
        val raw = engine.analyze(listOf(
            trace(keyboard, 1, 100, 400, String(mapping.encode("من"), Charsets.US_ASCII)),
        )).candidates
        assertEquals(listOf(WordCandidate("من", 98627000, 0)), raw)
        val now = 1_800_000_000_000L
        val model = AdaptiveWordModel()
        model.record("en", "cat", true, now)
        assertSame(raw, AdaptiveWordRanker.rank(raw, "ar", model, now))
    }
}
