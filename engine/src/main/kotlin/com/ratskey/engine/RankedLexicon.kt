package com.ratskey.engine

import java.io.Reader
import java.util.Locale

/**
 * Packed lexicon, in frequency-file order. Blank and unmappable entries keep their original rank;
 * normalization never sorts or deduplicates the source.
 */
class RankedLexicon(
    words: List<String>,
    mapping: CharacterMapping,
    private val locale: Locale = Locale.ROOT,
) {
    private val originals = words.toList()
    // Built with the lexicon on the dictionary worker. Never scan 100K+ words on a key tap.
    private val exactWords = originals.asSequence().filter { it.isNotBlank() }
        .map { DictionaryWordKey.normalize(it, locale) }.toList().toTypedArray().apply { sort() }
    private val positions = IntArray(words.size + 1)
    private val starts = ByteArray(words.size)
    private val ends = ByteArray(words.size)
    private val encoded: ByteArray

    init {
        val packed = java.io.ByteArrayOutputStream()
        words.forEachIndexed { index, word ->
            val codes = mapping.encode(word)
            positions[index] = packed.size()
            if (codes.isNotEmpty()) {
                starts[index] = codes.first()
                ends[index] = codes.last()
                packed.write(codes)
            }
            packed.write(10)
        }
        positions[words.size] = packed.size()
        encoded = packed.toByteArray()
    }

    val size: Int
        get() = originals.size

    fun word(index: Int): String = originals[index]

    fun containsWord(word: String): Boolean =
        word.isNotBlank() && exactWords.binarySearch(DictionaryWordKey.normalize(word, locale)) >= 0

    internal fun score(index: Int, matcher: GestureMatcher, rankOffset: Int): Int {
        if (!matcher.canStart(starts[index].toInt()) || !matcher.canEnd(ends[index].toInt()))
            return GestureMatcher.NO_MATCH
        return matcher.matchWord(
            encoded,
            positions[index],
            positions[index + 1] - 1,
            index + rankOffset,
        )
    }

    companion object {
        fun read(reader: Reader, mapping: CharacterMapping, locale: Locale = Locale.ROOT): RankedLexicon =
            reader.use {
                val text = it.readText()
                val lines = text.split('\n').toMutableList()
                // The original parser records an entry only when it encounters LF.
                // Preserve the unmatchable final slot in legacy files without a final newline.
                if (text.endsWith('\n')) lines.removeAt(lines.lastIndex)
                else if (lines.isNotEmpty()) lines[lines.lastIndex] = ""
                RankedLexicon(if (text.isEmpty()) emptyList() else lines, mapping, locale)
            }
    }
}
