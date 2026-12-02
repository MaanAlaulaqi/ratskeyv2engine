package com.ratskey.v2.data

import com.ratskey.engine.WordCandidate

/** Input-session boundary: preference lookup and accepted-word feedback, never editor text history. */
interface AdaptiveWordPreferences {
    fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate>
    fun record(language: String, word: String, explicit: Boolean)
}
