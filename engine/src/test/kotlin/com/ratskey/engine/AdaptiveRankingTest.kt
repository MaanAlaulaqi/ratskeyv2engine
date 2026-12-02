package com.ratskey.engine

import org.junit.Assert.*
import org.junit.Test

class AdaptiveRankingTest {
    private val now = 1_800_000_000_000L
    private val candidates = listOf(
        WordCandidate("car", 1000, 10),
        WordCandidate("cat", 850, 20),
        WordCandidate("cart", 700, 30),
    )

    @Test
    fun emptyAndUnrelatedModelsPreserveCandidateIdentityAndOrder() {
        val model = AdaptiveWordModel()
        assertSame(candidates, AdaptiveWordRanker.rank(candidates, "en", model, now))
        model.record("fr", "cat", true, now)
        model.record("en", "dog", true, now)
        assertSame(candidates, AdaptiveWordRanker.rank(candidates, "en", model, now))
    }

    @Test
    fun explicitChoicePromotesAmbiguousCandidateWithoutChangingRawScoresOrMembership() {
        val model = AdaptiveWordModel()
        repeat(3) { model.record("en", "CAT", true, now) }
        val ranked = AdaptiveWordRanker.rank(candidates, "en", model, now)
        assertEquals(listOf("cat", "car", "cart"), ranked.map { it.word })
        assertEquals(candidates.toSet(), ranked.toSet())
        assertEquals(candidates, AdaptiveWordRanker.rank(candidates, "fr", model, now))
        val clear = listOf(candidates[0].copy(score = 1600), candidates[1])
        repeat(100) { model.record("en", "cat", true, now) }
        assertEquals(clear, AdaptiveWordRanker.rank(clear, "en", model, now))
    }

    @Test
    fun explicitSelectionIsWeightedAndPreferenceDecaysWithoutOverflow() {
        val model = AdaptiveWordModel()
        model.record("en", "cat", false, now)
        model.record("en", "car", true, now)
        assertTrue(model.strength("en", "car", now) > model.strength("en", "cat", now))
        repeat(100) { model.record("en", "cat", true, now) }
        val strength = model.strength("en", "cat", now)
        assertEquals(AdaptiveWordModel.MAX_STRENGTH, strength)
        assertEquals(strength, model.strength("en", "cat", now - 1000))
        assertEquals(strength / 2, model.strength("en", "cat", now + AdaptiveWordModel.HALF_LIFE_MILLIS))
        assertEquals(0, model.strength("en", "cat", Long.MAX_VALUE))
        assertEquals(candidates, AdaptiveWordRanker.rank(candidates, "en", model, Long.MAX_VALUE))
    }

    @Test
    fun modelBoundsEntriesAndNormalizesCaseAndCanonicalUnicodeOnly() {
        val model = AdaptiveWordModel(maxEntries = 3)
        model.record("fr", "cafe\u0301", true, now)
        assertTrue(model.strength("fr", "CAFÉ", now) > 0)
        assertEquals(0, model.strength("fr", "cafe", now))
        model.record("ar", "مَرْحَبًا", true, now)
        assertTrue(model.strength("ar", "مَرْحَبًا", now) > 0)
        model.record("en", "two words", true, now)
        model.record("en", "test@example.com", true, now)
        assertEquals(2, model.entries().size)
        model.record("en", "cat", false, now)
        model.record("en", "dog", true, now + 1)
        assertEquals(3, model.entries().size)
        assertEquals(0, model.strength("en", "cat", now))
    }

    @Test
    fun tiesRemainStableAndZeroScoresCannotOutrankPositiveScores() {
        val tied = listOf(WordCandidate("car", 0, 20), WordCandidate("cat", 0, 10))
        val model = AdaptiveWordModel()
        repeat(100) { model.record("en", "cat", true, now) }
        assertEquals(tied, AdaptiveWordRanker.rank(tied, "en", model, now))
        val clear = listOf(tied[0].copy(score = 1), tied[1])
        assertEquals(clear, AdaptiveWordRanker.rank(clear, "en", model, now))
    }
    @Test
    fun equalPositiveScoresRemainStableUntilPreferenceBreaksTie() {
        val tied = listOf(candidates[0], candidates[1].copy(score = 1000))
        val model = AdaptiveWordModel()
        model.record("en", "car", true, now)
        model.record("en", "cat", true, now)
        assertSame(tied, AdaptiveWordRanker.rank(tied, "en", model, now))
        model.record("en", "cat", true, now)
        assertEquals(listOf("cat", "car"), AdaptiveWordRanker.rank(tied, "en", model, now).map { it.word })
    }

    @Test
    fun maximumIntScoresDoNotOverflowOrModifyRawValues() {
        val high = listOf(
            WordCandidate("car", Int.MAX_VALUE, 0),
            WordCandidate("cat", Int.MAX_VALUE - 1, 1),
        )
        val model = AdaptiveWordModel()
        repeat(10) { model.record("en", "cat", true, now) }
        val ranked = AdaptiveWordRanker.rank(high, "en", model, now)
        assertEquals(listOf(high[1], high[0]), ranked)
    }
}
