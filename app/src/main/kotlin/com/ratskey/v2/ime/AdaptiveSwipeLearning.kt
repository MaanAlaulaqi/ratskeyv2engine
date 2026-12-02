package com.ratskey.v2.ime

import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences

/** One pending swipe; a displayed or replaced candidate is never itself a learning event. */
internal class AdaptiveSwipeLearning(private val preferences: AdaptiveWordPreferences?) {
    private data class Pending(val language: String, val word: String, val explicit: Boolean)

    private var enabled = true
    private var awaiting: Pending? = null
    val pending get() = awaiting != null

    fun setEnabled(value: Boolean) {
        if (enabled != value) cancel()
        enabled = value
    }

    fun rank(language: String, candidates: List<WordCandidate>, eligible: Boolean): List<WordCandidate> =
        if (enabled && eligible) preferences?.rank(language, candidates) ?: candidates else candidates

    /** Start only after the editor accepts composing text in an eligible field. */
    fun start(language: String, word: String, accepted: Boolean) {
        awaiting =
            if (enabled && accepted && preferences != null) Pending(language, word, false) else null
    }

    /** Changing the candidate replaces, rather than reinforces, the initial pending choice. */
    fun choose(language: String, previous: String, word: String, accepted: Boolean) {
        val prior = awaiting
        awaiting =
            if (enabled && accepted && prior?.language == language && prior.word == previous)
                prior.copy(word = word, explicit = prior.explicit || previous != word)
            else null
    }

    fun finish(language: String, word: String, verified: Boolean) {
        val prior = awaiting
        awaiting = null
        if (enabled && verified && prior?.language == language && prior.word == word)
            preferences?.record(language, word, prior.explicit)
    }

    fun cancel() { awaiting = null }
}
