package com.ratskey.v2.ime

internal object WordDeletion {
    /** UTF-16 lengths for InputConnection; walk whole code points, retaining language joiners. */
    fun lengths(
        before: String,
        after: String,
        joiners: Set<Char>,
        bothSides: Boolean,
    ): Pair<Int, Int> {
        fun mark(c: Int) =
            when (Character.getType(c)) {
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt() -> true
                else -> false
            }
        fun word(c: Int): Boolean =
            Character.isLetterOrDigit(c) ||
                mark(c) ||
                (c <= Char.MAX_VALUE.code && c.toChar() in joiners)
        var start = before.length
        val adjacent = start > 0 && word(before.codePointBefore(start))
        while (start > 0 && !word(before.codePointBefore(start))) start -=
            Character.charCount(before.codePointBefore(start))
        if (start == 0) return 0 to 0
        while (start > 0 && word(before.codePointBefore(start))) start -=
            Character.charCount(before.codePointBefore(start))
        var end = 0
        if (bothSides && adjacent)
            while (end < after.length && word(after.codePointAt(end))) end +=
                Character.charCount(after.codePointAt(end))
        return before.length - start to end
    }
}
