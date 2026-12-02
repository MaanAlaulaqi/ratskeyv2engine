package com.ratskey.v2.ime

/** Optimistic editor offsets plus bounded history of our own asynchronous text updates. */
internal class SelectionState {
    private var start = 0
    private var end = 0
    private var composingStart: Int? = null
    private val expected = ArrayDeque<Pair<Int, Int>>()
    private val recent = ArrayDeque<Pair<Int, Int>>()
    private var unknownUpdate = false

    val cursorStart get() = start

    val cursorEnd
        get() = end

    val compositionOrigin
        get() = composingStart

    fun reset(start: Int, end: Int) {
        this.start = start.coerceAtLeast(0)
        this.end = end.coerceAtLeast(0)
        composingStart = null
        expected.clear()
        recent.clear()
        unknownUpdate = false
    }

    /** A restart can resume only the same collapsed cursor position (or unknown offsets). */
    fun canResume(newStart: Int, newEnd: Int): Boolean =
        (newStart < 0 && newEnd < 0) || (newStart == newEnd && newEnd == end && start == end)

    fun restoreComposition(cursor: Int, length: Int) {
        start = cursor
        end = cursor
        composingStart = (cursor - length).coerceAtLeast(0)
        remember(cursor to cursor)
        expected.clear()
        unknownUpdate = false
    }

    fun replaceText(length: Int, composing: Boolean) {
        val origin = composingStart ?: minOf(start, end)
        composingStart = if (composing) origin else null
        expect(origin + length)
    }

    fun expectCursor(position: Int) {
        composingStart = null
        expect(position)
    }

    fun expectSelection(start: Int, end: Int) {
        composingStart = null
        expectRange(start, end)
    }

    fun finishComposition() {
        composingStart = null
    }

    fun deleteBefore(length: Int) {
        composingStart = null
        expect((minOf(start, end) - length).coerceAtLeast(0))
    }

    fun acceptUnknownUpdate() {
        composingStart = null
        // A raw/editor-controlled edit has no predictable endpoint. Do not let a
        // pending acknowledgement from earlier optimistic edits hide its update.
        expected.clear()
        recent.clear()
        unknownUpdate = true
    }

    private fun remember(range: Pair<Int, Int>) {
        recent.addLast(range)
        if (recent.size > 32) recent.removeFirst()
    }

    private fun expect(position: Int) = expectRange(position, position)

    private fun expectRange(start: Int, end: Int) {
        this.start = start
        this.end = end
        unknownUpdate = false
        val range = start to end
        expected.addLast(range)
        remember(range)
        if (expected.size > 32) expected.removeFirst()
    }

    fun update(newStart: Int, newEnd: Int): Boolean = update(start, end, newStart, newEnd)

    /** Ignore acknowledgements and delayed duplicates, but not genuine external selection moves. */
    fun update(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int): Boolean {
        if (newStart < 0 || newEnd < 0) return false
        if (unknownUpdate) {
            // A no-op key may acknowledge the same cursor. Consume that update too.
            reset(newStart, newEnd)
            return false
        }
        val range = newStart to newEnd
        val match = expected.indexOfLast { it == range }
        if (match >= 0) {
            repeat(match + 1) { expected.removeFirst() }
            if (expected.isEmpty()) {
                start = newStart
                end = newEnd
            }
            return false
        }
        if (newStart == start && newEnd == end) return false
        // The host can coalesce updates or deliver an earlier callback after newer text is visible.
        // A move whose old selection is the current cursor is instead a real user action.
        if (range in recent && (oldStart != start || oldEnd != end)) return false
        reset(newStart, newEnd)
        return true
    }
}
