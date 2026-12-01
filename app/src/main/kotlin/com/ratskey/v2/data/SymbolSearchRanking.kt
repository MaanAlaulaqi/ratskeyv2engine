package com.ratskey.v2.data

import java.util.Locale

/** Search relevance only; does not affect gesture recognition or dictionary ranking. */
internal object SymbolSearchRanking {
    private val spaces = Regex("\\s+")
    private val keywordSeparators = Regex("[\\s|]+")
    fun normalize(value: String) = value.lowercase(Locale.ROOT).trim()
    fun terms(value: String) = normalize(value).split(spaces).filter { it.isNotEmpty() }

    data class Index(val glyph: String, val name: String, val keywords: String) {
        private val normalizedName = normalize(name)
        private val normalizedKeywords = normalize(keywords)
        private val nameWords = terms(name).toSet()
        private val keywordWords = normalizedKeywords.split(keywordSeparators).filter { it.isNotBlank() }.toSet()
        private val phrases = normalizedKeywords.split('|').map { it.trim() }.toSet()

        fun score(query: String, words: List<String>): Int? {
            if (query == glyph) return 0
            if (query == normalizedName) return 1
            if (query in phrases) return 2
            var score = 0
            for (term in words) score += when {
                term in nameWords -> 3
                term in keywordWords -> 4
                nameWords.any { it.startsWith(term) } -> 6
                keywordWords.any { it.startsWith(term) } -> 8
                term in normalizedName || term in normalizedKeywords -> 12
                else -> return null
            }
            return score + 3
        }
    }
}
