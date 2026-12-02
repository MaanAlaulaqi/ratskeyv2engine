package com.ratskey.v2.ime

import java.text.BreakIterator
import java.util.Locale

/** A bounded text snapshot; never steps inside a grapheme, and reverses at either edge. */
internal class TrackpadBuffer(val text: String, val offset: Int, cursor: Int) {
    private val stops = graphemeStops(text)
    private val lines =
        mutableListOf(0).apply { text.forEachIndexed { index, c -> if (c == '\n') add(index + 1) } }
    private var visualStart: Int? = null
    private var visualEnd: Int? = null
    private var firstVisualLine: Int? = null
    private var lastVisualLine: Int? = null
    private var wrappedVisualLines = false
    private var index = nearestStop((cursor - offset).coerceIn(0, text.length))
    private var preferredColumn: Int? = null
    val position: Int
        get() = offset + stops[index]

    val end: Int
        get() = offset + text.length

    /** Keep editor-provided wrapped line boundaries when leaving spatial mode. */
    fun addVisualLines(starts: List<Int>, start: Int, end: Int) {
        val valid = starts.filter { absolute ->
            val relative = absolute - offset
            relative in 0 until text.length && stops.binarySearch(relative) >= 0
        }
        if (valid.isEmpty()) return
        visualStart = start
        visualEnd = end
        firstVisualLine = valid.minOrNull()
        lastVisualLine = valid.maxOrNull()
        // Do not infer wrapping from a single clipped horizontal editor line.
        wrappedVisualLines = valid.size > 1 && valid.any { absolute ->
            val relative = absolute - offset
            relative > 0 && text[relative - 1] != '\n'
        }
        lines.addAll(valid.map { it - offset })
        val merged = lines.distinct().sorted()
        lines.clear()
        lines.addAll(merged)
    }

    fun move(horizontal: Int, vertical: Int): Int {
        if (vertical != 0) {
            val line = lines.indexOfLast { it <= stops[index] }.coerceAtLeast(0)
            val column =
                preferredColumn ?: (index - nearestStop(lines[line])).also { preferredColumn = it }
            val target = (line + vertical).coerceIn(0, lines.lastIndex)
            val first = nearestStop(lines[target])
            // A wrapped line's boundary belongs to the next line; use the last
            // grapheme insertion position before it, not a UTF-16 code unit.
            val last =
                if (target < lines.lastIndex) nearestStop(lines[target + 1]) - 1
                else stops.lastIndex
            index = (first + column).coerceIn(first, last)
        }
        if (horizontal != 0) {
            index = (index + horizontal).coerceIn(0, stops.lastIndex)
            preferredColumn = null
        }
        return position
    }

    fun edge(horizontal: Int, vertical: Int): Int {
        if (horizontal == 0 && vertical != 0 && wrappedVisualLines) {
            val currentLine = lines.indexOfLast { it <= stops[index] }
            val currentLinePosition = offset + lines[currentLine]
            val adjacent = lines.getOrNull(currentLine + if (vertical > 0) 1 else -1)
                ?.let { offset + it }
            // The next wrapped row beyond measured geometry may be closer than
            // the next hard newline. Step graphemes rather than skipping unseen
            // text. Within the measured rows, continue preserving the column.
            val unmeasuredDown = vertical > 0 &&
                visualEnd?.let { it < end && (adjacent == null || adjacent > it) } == true &&
                lastVisualLine?.let { currentLinePosition >= it } == true
            val unmeasuredUp = vertical < 0 &&
                visualStart?.let { it > offset && (adjacent == null || adjacent < it) } == true &&
                firstVisualLine?.let { currentLinePosition <= it } == true
            if (unmeasuredDown || unmeasuredUp) return move(vertical, 0)
        }
        return move(horizontal, vertical)
    }

    fun jump(position: Int): Int {
        index = nearestStop((position - offset).coerceIn(0, text.length))
        preferredColumn = null
        return this.position
    }

    private fun nearestStop(value: Int): Int {
        val result = stops.binarySearch(value)
        if (result >= 0) return result
        val upper = (-result - 1).coerceIn(1, stops.lastIndex.coerceAtLeast(1))
        return if (upper >= stops.size || value - stops[upper - 1] <= stops[upper] - value)
            upper - 1
        else upper
    }

    companion object {
        private fun graphemeStops(text: String): IntArray {
            // Extended grapheme clusters on Linux/JVM and Android's ICU regex implementation.
            val extended =
                runCatching {
                        val matcher = java.util.regex.Pattern.compile("\\X").matcher(text)
                        buildList {
                                add(0)
                                while (matcher.find()) add(matcher.end())
                            }
                            .toIntArray()
                    }
                    .getOrNull()
            if (extended != null && extended.last() == text.length) return extended
            val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
            return buildList {
                    var next = iterator.first()
                    while (next != BreakIterator.DONE) {
                        add(next)
                        next = iterator.next()
                    }
                }
                .toIntArray()
        }
    }
}
