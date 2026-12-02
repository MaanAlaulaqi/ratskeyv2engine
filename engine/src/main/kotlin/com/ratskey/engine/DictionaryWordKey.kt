package com.ratskey.engine

import java.text.Normalizer
import java.util.Locale

/** Exact lexical identity, independent of gesture-token normalization and dictionary frequency. */
object DictionaryWordKey {
    fun normalize(word: String, locale: Locale): String =
        Normalizer.normalize(
            Normalizer.normalize(word, Normalizer.Form.NFC).lowercase(locale),
            Normalizer.Form.NFC,
        )

    fun isMark(code: Int): Boolean = when (Character.getType(code)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }

    /** An explicit personal entry is one bounded word, not an address or sentence. */
    fun isValid(word: String): Boolean {
        if (word.length !in 1..64) return false
        var index = 0
        var hasLetter = false
        while (index < word.length) {
            val code = word.codePointAt(index)
            if (Character.isLetter(code)) hasLetter = true
            else if (!isMark(code) && code != '\''.code && code != '’'.code && code != '-'.code) return false
            index += Character.charCount(code)
        }
        return hasLetter
    }
    /** The matcher can consume at most 31 mapped tokens; marks and word joiners need no key. */
    fun isSwipeable(word: String, mapping: CharacterMapping): Boolean {
        if (!isValid(word) || mapping.encode(word).size !in 1..31) return false
        var index = 0
        while (index < word.length) {
            val code = word.codePointAt(index)
            if (Character.isLetter(code) &&
                (code > Char.MAX_VALUE.code || mapping.token(code.toChar()) == null)
            ) return false
            index += Character.charCount(code)
        }
        return true
    }
}
