package com.ratskey.v2.ime

import com.ratskey.engine.WordCandidate

/** Bounded, ephemeral editor-session records; offsets and lengths are UTF-16, just like Android. */
internal class SwipeEvaluationLedger(private val limit: Int = 64) {
    data class Entry(
        val id: Long,
        val start: Int,
        val word: String,
        val alternatives: List<WordCandidate>,
        val revision: Long,
        val corrected: Boolean = false,
    ) {
        val end get() = start + word.length
    }

    private val entries = mutableListOf<Entry>()
    private var nextId = 0L
    val isEmpty get() = entries.isEmpty()

    fun add(start: Int, word: String, alternatives: List<WordCandidate>, revision: Long): Entry? {
        if (start < 0 || word.isEmpty() || word.length > 128 || start > Int.MAX_VALUE - word.length ||
            alternatives.size < 2 || alternatives.none { it.word == word }
        ) return null
        entries.removeAll { start < it.end && it.start < start + word.length }
        val entry = Entry(++nextId, start, word, alternatives.toList(), revision)
        entries.add(entry)
        if (entries.size > limit) entries.removeAt(0)
        return entry
    }

    /** Prefer the word ending at the cursor over one starting there; exclude whitespace. */
    fun at(cursor: Int): Entry? = entries.lastOrNull { cursor > it.start && cursor <= it.end }
        ?: entries.lastOrNull { cursor == it.start }

    fun remove(entry: Entry) { entries.remove(entry) }

    fun clear() { entries.clear() }

    fun edit(start: Int, end: Int, insertedLength: Int) {
        if (start < 0 || end < start || insertedLength < 0) return clear()
        val delta = insertedLength.toLong() - (end - start)
        val shifted = entries.mapNotNull {
            when {
                it.end <= start -> it
                it.start >= end -> {
                    val offset = it.start.toLong() + delta
                    if (offset !in 0..(Int.MAX_VALUE - it.word.length).toLong()) null
                    else it.copy(start = offset.toInt())
                }
                else -> null
            }
        }
        entries.clear()
        entries.addAll(shifted)
    }

    fun replace(entry: Entry, word: String): Entry? {
        if (entry !in entries || word.isEmpty() || entry.alternatives.none { it.word == word }) return null
        edit(entry.start, entry.end, word.length)
        return entry.copy(id = ++nextId, word = word, corrected = true).also { entries.add(it) }
    }
}
