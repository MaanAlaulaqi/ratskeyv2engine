package com.ratskey.engine

import java.util.Locale
import java.util.SortedSet
import java.util.TreeSet

data class LanguageRules(
    val mapping: CharacterMapping = CharacterMapping.LATIN,
    val prefixes: Map<Char, String> = emptyMap(),
    val locale: Locale = Locale.ROOT,
)

data class WordCandidate(val word: String, val score: Int, val dictionaryIndex: Int)

data class RecognitionResult(val candidates: List<WordCandidate>, val wordFound: String?)

/** Ranking and correction are independent of Android and the touch/rendering layer. */
class WordRecognitionEngine(
    private val dictionary: RankedLexicon,
    private val rules: LanguageRules,
    private val personalDictionary: RankedLexicon? = null,
) {
    private class Result(
        var score: Int,
        val rankScore: Int,
        var word: String,
        val index: Int,
        val prefix: String,
    ) : Comparable<Result> {
        override fun compareTo(other: Result): Int {
            if (score != other.score) return other.score.compareTo(score)
            if (index != other.index) return index.compareTo(other.index)
            return word.compareTo(other.word)
        }
    }

    // Per-analysis scratch state: concurrent editor/search callers must not share recognition output.
    private class Session(val forceLower: Boolean) {
        var wordFound: String? = null
    }

    /** Lexical membership is not limited by gesture coverage or candidate scan caps. */
    fun containsWord(word: String): Boolean =
        dictionary.containsWord(word) || personalDictionary?.containsWord(word) == true

    fun analyze(traces: List<GestureTrace>, forceLower: Boolean = false): RecognitionResult {
        val mutable = traces.toMutableList()
        val session = Session(forceLower)
        val ranked = analyzeWithDoubleTap(mutable, session)
        return output(processResults(ranked, mutable, session), session)
    }

    fun correct(
        traces: List<GestureTrace>,
        keyboard: KeyboardGeometry,
        word: String,
        prefix: String = "",
    ): RecognitionResult {
        val session = Session(false)
        return output(
            correctInternal(traces.toMutableList(), keyboard, word, prefix, session),
            session,
        )
    }

    private fun output(results: SortedSet<Result>?, session: Session) =
        RecognitionResult(
            results.orEmpty().take(16).map { WordCandidate(it.word, it.score, it.index) },
            session.wordFound,
        )

    private fun analyzeRaw(
        traces: MutableList<GestureTrace>,
        word: String?,
        split: Boolean,
        session: Session,
    ): SortedSet<Result>? {
        session.wordFound = null
        if (traces.isEmpty()) return null
        traces.sortWith { a, b -> a.startTime.compareTo(b.startTime) }
        val results = scan(dictionary, traces, 0, word, split, session)
        personalDictionary?.let { results.addAll(scan(it, traces, 1000, word, split, session)) }
        return results
    }

    private fun scan(
        lexicon: RankedLexicon,
        traces: List<GestureTrace>,
        rankOffset: Int,
        word: String?,
        split: Boolean,
        session: Session,
    ): SortedSet<Result> {
        val results = TreeSet<Result>()
        // Matchers retain scratch arrays for a scan; never reuse one for concurrent analyses.
        val matcher = GestureMatcher(traces)
        var prefixedMatcher: GestureMatcher? = null
        var prefix = ""
        if (split && traces.size > 1) {
            val first = traces[0]
            if (first.keys.size == 1 && first.endTime < traces[1].startTime) {
                val token = if (first.explicit == '\u0000') first.keys[0].key else first.explicit
                rules.prefixes[token]?.let {
                    prefix = it
                    prefixedMatcher = GestureMatcher(traces.subList(1, traces.size))
                }
            }
        }
        for (i in 0 until lexicon.size) {
            val score = lexicon.score(i, matcher, rankOffset)
            if (score != GestureMatcher.NO_MATCH) {
                val candidate = lexicon.word(i)
                results.add(Result(score, 0, candidate, i, ""))
                if (
                    session.wordFound == null &&
                        word != null &&
                        word.equals(candidate, ignoreCase = true)
                )
                    session.wordFound = candidate
                if (results.size > 200) break
            }
            val alternative = prefixedMatcher
            if (alternative != null) {
                val prefixedScore = lexicon.score(i, alternative, rankOffset)
                if (prefixedScore != GestureMatcher.NO_MATCH) {
                    val candidate = lexicon.word(i)
                    results.add(Result(prefixedScore, 0, candidate, i, prefix))
                    if (
                        session.wordFound == null &&
                            word != null &&
                            word.equals(candidate, ignoreCase = true)
                    )
                        session.wordFound = candidate
                    if (results.size > 200) break
                }
            }
        }
        return results
    }

    private fun canSplitDoubleTap(traces: List<GestureTrace>): Boolean {
        if (traces.size < 3) return false
        val (first, second, third) = traces
        if (first.keys.size > 1 || second.keys.size > 1) return false
        if (first.endTime > third.startTime || second.endTime > third.startTime) return false
        if (third.keys.size > 1) return true
        return traces.size > 3 && third.endTime > traces[3].startTime
    }

    private fun analyzeWithDoubleTap(
        traces: MutableList<GestureTrace>,
        session: Session,
    ): SortedSet<Result>? {
        val base = analyzeRaw(traces, null, true, session)
        if (!canSplitDoubleTap(traces)) return base
        val first = analyzeRaw(traces.subList(0, 2), null, false, session)
        if (first.isNullOrEmpty()) return base
        val second = analyzeRaw(traces.subList(2, traces.size), null, false, session)
        if (second.isNullOrEmpty()) return base
        return (base ?: TreeSet()).apply { addAll(combine(first, second)) }
    }

    /** The source loop deliberately takes at most N-1 leading candidates on the left. */
    private fun combine(first: SortedSet<Result>, second: SortedSet<Result>): SortedSet<Result> {
        val results = TreeSet<Result>()
        for (a in first.take((minOf(first.size, 3) - 1).coerceAtLeast(0))) {
            for (b in second.take(3)) {
                val score = (a.score.toDouble() / 1.0E8 * b.score.toDouble()).toInt()
                results.add(Result(score, a.rankScore, "${a.word} ${b.word}", a.index, a.prefix))
            }
        }
        return results
    }

    private fun correctInternal(
        traces: MutableList<GestureTrace>,
        keyboard: KeyboardGeometry,
        word: String,
        prefix: String,
        session: Session,
    ): SortedSet<Result>? {
        if (traces.isEmpty()) return null
        val start = traces.first().startTime
        for (i in prefix.indices.reversed()) {
            typedTrace(start - 1000 + i * 10L, keyboard, prefix[i], rules.mapping)?.let {
                traces.add(0, it)
            }
        }
        val ranked =
            processResults(analyzeRaw(traces, word, false, session), traces, session) ?: TreeSet()
        if (ranked.isNotEmpty()) return promoteCorrection(ranked, word)
        for (i in maxOf(1, prefix.length) until traces.size - 1) {
            val trace = traces[i]
            val char = trace.keys[0].key
            if (char in "cvbn") {
                val key = keyboard.key(char) ?: continue
                val boundary = key.y + key.height * 2 / 3
                if (boundary < trace.path.first().y && i + 1 < word.length) {
                    val left =
                        correctInternal(
                            traces.subList(0, i),
                            keyboard,
                            word.substring(0, i),
                            "",
                            session,
                        )
                    if (!left.isNullOrEmpty()) {
                        val right =
                            correctInternal(
                                traces.subList(i + 1, traces.size),
                                keyboard,
                                word.substring(i + 1),
                                "",
                                session,
                            )
                        if (!right.isNullOrEmpty()) ranked.addAll(combine(left, right))
                    }
                }
            }
        }
        return ranked
    }

    private fun processResults(
        results: SortedSet<Result>?,
        traces: List<GestureTrace>,
        session: Session,
    ): SortedSet<Result>? {
        if (results == null) return null
        val explicit = mutableMapOf<Int, Char>()
        for ((index, trace) in traces.withIndex()) {
            if (trace.keys.size > 1) break
            if (trace.explicit != '\u0000') explicit[index] = trace.explicit
        }
        val firstCap = traces.firstOrNull()?.capitalStart == true
        val allCap = firstCap && traces.all { it.capitalEnd }
        val output = TreeSet<Result>()
        var combos = 0
        val locale = rules.locale
        for (result in results) {
            if (output.size >= 16) return output
            var word = result.word
            if (result.prefix.isNotEmpty()) {
                if (combos++ >= 3) continue
                word = result.prefix + word
            }
            word =
                when {
                    session.forceLower -> word.lowercase(locale)
                    allCap -> word.uppercase(locale)
                    firstCap -> word.substring(0, 1).uppercase(locale) + word.substring(1)
                    else -> word
                }
            result.word = word
            if (
                explicit.any { (index, char) ->
                    index >= word.length || Character.toLowerCase(word[index]) != char
                }
            )
                continue
            output.add(result)
        }
        return output
    }

    private fun promoteCorrection(results: SortedSet<Result>, word: String): SortedSet<Result> {
        val firstNonLetter = word.indexOfFirst { !Character.isLetter(it) }
        val output = TreeSet<Result>()
        var promote = 2
        for (result in results) {
            val nonLetter = result.word.indexOfFirst { !Character.isLetter(it) }
            if (firstNonLetter >= 0) {
                if (firstNonLetter != nonLetter || word[firstNonLetter] != result.word[nonLetter])
                    result.score /= 1000
            } else if (promote > 0 && word.length == result.word.length && nonLetter < 0) {
                promote--
                result.score *= 10
            }
            output.add(result)
            if (output.size > 50) return output
        }
        return output
    }

    companion object {
        fun typedTrace(
            time: Long,
            keyboard: KeyboardGeometry,
            letter: Char,
            mapping: CharacterMapping,
        ): GestureTrace? {
            if (!Character.isLetter(letter)) return null
            val token = mapping.token(letter) ?: return null
            val key = keyboard.key(token) ?: return null
            val capital = Character.isUpperCase(letter)
            val builder = TraceBuilder(time.toInt(), time, keyboard, capital)
            builder.acquire(
                (key.x + key.width / 2).toFloat(),
                (key.y + key.height / 2).toFloat(),
                time,
                false,
            )
            // A synthetic tap needs a nonzero duration so the final key is
            // eligible for the matcher's strict end-time coverage check.
            return builder.finish(time + 1, capitalEnd = capital, explicit = letter)
        }
    }
}
