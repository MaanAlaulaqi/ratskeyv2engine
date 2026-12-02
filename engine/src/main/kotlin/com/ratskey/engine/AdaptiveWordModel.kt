package com.ratskey.engine

import java.text.Normalizer
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/** Aggregate, language-local preferences only; no raw gestures, editor identities or phrases. */
class AdaptiveWordModel(private val maxEntries: Int = MAX_ENTRIES) {
    data class Entry(val language: String, val word: String, val strength: Int, val updatedAt: Long)

    private data class Key(val language: String, val word: String)

    private val preferences = mutableMapOf<Key, Entry>()

    init { require(maxEntries in 1..MAX_ENTRIES) }

    /** Call after a word is accepted, rather than merely suggested. */
    fun record(language: String, word: String, explicit: Boolean, now: Long): Boolean {
        val key = key(language, word) ?: return false
        val old = preferences[key]
        val weight = if (explicit) 4 * ACCEPTANCE_WEIGHT else ACCEPTANCE_WEIGHT
        val entry = Entry(
            key.language,
            key.word,
            (decayed(old, now) + weight).coerceAtMost(MAX_STRENGTH),
            maxOf(0L, now, old?.updatedAt ?: 0L),
        )
        return put(key, entry, now)
    }

    fun strength(language: String, word: String, now: Long): Int =
        key(language, word)?.let { decayed(preferences[it], now) } ?: 0

    fun entries(): List<Entry> = preferences.values.toList()

    internal val isEmpty: Boolean get() = preferences.isEmpty()

    /** Restore only validated, bounded records. Versioning and disk IO belong to the store. */
    fun restore(entry: Entry): Boolean {
        val key = key(entry.language, entry.word) ?: return false
        if (entry.word != key.word || entry.language != key.language ||
            entry.strength !in 1..MAX_STRENGTH || entry.updatedAt < 0L ||
            key in preferences || preferences.size >= maxEntries
        ) return false
        preferences[key] = entry
        return true
    }

    /** Combine a preference accumulated while asynchronous loading was in progress. */
    fun merge(entry: Entry, now: Long) {
        val key = key(entry.language, entry.word) ?: return
        if (entry.strength !in 1..MAX_STRENGTH || entry.updatedAt < 0L) return
        val old = preferences[key]
        val timestamp = maxOf(now, entry.updatedAt, old?.updatedAt ?: 0L)
        val combined = (decayed(old, timestamp) + decayed(entry, timestamp)).coerceAtMost(MAX_STRENGTH)
        if (combined > 0) put(key, Entry(key.language, key.word, combined, timestamp), timestamp)
    }

    private fun put(key: Key, entry: Entry, now: Long): Boolean {
        if (key !in preferences && preferences.size >= maxEntries) {
            // Evict weakest/oldest first, with deterministic ties across restarts.
            var weakest: Map.Entry<Key, Entry>? = null
            var weakestStrength = Int.MAX_VALUE
            for (candidate in preferences.entries) {
                val strength = decayed(candidate.value, now)
                val current = weakest?.value
                if (current == null || strength < weakestStrength ||
                    (strength == weakestStrength && earlier(candidate.value, current))
                ) {
                    weakest = candidate
                    weakestStrength = strength
                }
            }
            preferences.remove(weakest?.key ?: return false)
        }
        preferences[key] = entry
        return true
    }

    private fun earlier(a: Entry, b: Entry): Boolean =
        when {
            a.updatedAt != b.updatedAt -> a.updatedAt < b.updatedAt
            a.language != b.language -> a.language < b.language
            else -> a.word < b.word
        }

    private fun key(language: String, word: String): Key? {
        if (language.length !in 2..32 || !LANGUAGE.matches(language) || word.length !in 1..MAX_WORD_LENGTH) return null
        val canonical = Normalizer.normalize(
            Normalizer.normalize(word, Normalizer.Form.NFC)
                .lowercase(Locale.forLanguageTag(language)),
            Normalizer.Form.NFC,
        )
        if (canonical.length !in 1..MAX_WORD_LENGTH) return null
        var hasLetter = false
        var index = 0
        while (index < canonical.length) {
            val codePoint = canonical.codePointAt(index)
            if (Character.isLetter(codePoint)) hasLetter = true
            else if (Character.getType(codePoint) !in MARKS && codePoint !in JOINERS) return null
            index += Character.charCount(codePoint)
        }
        return if (hasLetter) Key(language, canonical) else null
    }

    companion object {
        const val MAX_ENTRIES = 4096
        const val MAX_WORD_LENGTH = 64
        const val MAX_STRENGTH = 16000
        const val HALF_LIFE_MILLIS = 30L * 24 * 60 * 60 * 1000
        private const val ACCEPTANCE_WEIGHT = 1000
        private val LANGUAGE = Regex("[a-z]{2,3}(?:-[A-Za-z0-9]{2,8})*")
        private val MARKS = setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
        )
        private val JOINERS = setOf('\''.code, '’'.code, '-'.code)

        private fun decayed(entry: Entry?, now: Long): Int {
            if (entry == null) return 0
            val elapsed = now.coerceAtLeast(entry.updatedAt) - entry.updatedAt
            if (elapsed == 0L) return entry.strength
            return (entry.strength * 0.5.pow(elapsed.toDouble() / HALF_LIFE_MILLIS)).roundToInt()
        }
    }
}

/**
 * Relative boost capped at 50% of a candidate's original score. The recognizer already mixes
 * gesture probability and dictionary frequency on a wide scale; absolute bonuses would overwhelm
 * low-scoring gestures. Keep raw scores, candidate membership, and original tie ordering intact.
 */
object AdaptiveWordRanker {
    fun rank(
        candidates: List<WordCandidate>,
        language: String,
        model: AdaptiveWordModel,
        now: Long,
    ): List<WordCandidate> {
        if (candidates.size < 2 || model.isEmpty) return candidates
        val strengths = candidates.map {
            if (it.score > 0) model.strength(language, it.word, now) else 0
        }
        if (strengths.none { it > 0 }) return candidates
        val scores = candidates.mapIndexed { index, candidate ->
            candidate.score.toLong() * (2L * AdaptiveWordModel.MAX_STRENGTH + strengths[index])
        }
        if (scores.zipWithNext().all { (left, right) -> left >= right }) return candidates
        return candidates.indices.sortedByDescending { scores[it] }.map { candidates[it] }
    }
}
