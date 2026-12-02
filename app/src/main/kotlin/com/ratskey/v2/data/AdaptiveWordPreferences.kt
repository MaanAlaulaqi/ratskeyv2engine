package com.ratskey.v2.data

import com.ratskey.engine.WordCandidate

/** Input-session boundary: preference lookup and accepted-word feedback, never editor text history. */
interface AdaptiveWordPreferences {
    /** Process-local generation; outstanding feedback from before a reset is invalid. */
    val resetRevision: Long get() = 0L

    fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate>
    fun record(language: String, word: String, explicit: Boolean)

    fun recordIfCurrent(language: String, word: String, explicit: Boolean, revision: Long) {
        if (revision == resetRevision) record(language, word, explicit)
    }
}
