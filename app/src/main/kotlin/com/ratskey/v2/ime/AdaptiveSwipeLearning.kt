package com.ratskey.v2.ime

import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences

/** One pending swipe; a displayed or replaced candidate is never itself a learning event. */
internal class AdaptiveSwipeLearning(private val preferences: AdaptiveWordPreferences?) {
    private data class Pending(val language: String, val word: String, val explicit: Boolean, val revision: Long)

    private var enabled = true
    private var awaiting: Pending? = null
    val revision get() = preferences?.resetRevision ?: 0L
    val pending get() = awaiting?.revision == revision

    fun setEnabled(value: Boolean) {
        if (enabled != value) cancel()
        enabled = value
    }

    fun rank(language: String, candidates: List<WordCandidate>, eligible: Boolean): List<WordCandidate> =
        if (enabled && eligible) preferences?.rank(language, candidates) ?: candidates else candidates

    /** Start only after the editor accepts composing text in an eligible field. */
    fun start(language: String, word: String, accepted: Boolean, expectedRevision: Long = revision) {
        awaiting =
            if (enabled && accepted && preferences != null && expectedRevision == revision)
                Pending(language, word, false, expectedRevision)
            else null
    }

    /** Changing the candidate replaces, rather than reinforces, the initial pending choice. */
    fun choose(language: String, previous: String, word: String, accepted: Boolean) {
        val prior = awaiting
        awaiting =
            if (enabled && accepted && prior?.language == language && prior.word == previous && prior.revision == revision)
                prior.copy(word = word, explicit = prior.explicit || previous != word)
            else null
    }

    fun finish(language: String, word: String, verified: Boolean) {
        val prior = awaiting
        awaiting = null
        if (enabled && verified && prior?.language == language && prior.word == word)
            preferences?.recordIfCurrent(language, word, prior.explicit, prior.revision)
    }

    /** A historical correction is a new explicit signal, never another acceptance of the old word. */
    fun correct(language: String, word: String, expectedRevision: Long) {
        if (enabled && expectedRevision == revision)
            preferences?.recordIfCurrent(language, word, true, expectedRevision)
    }

    fun cancel() { awaiting = null }
}
