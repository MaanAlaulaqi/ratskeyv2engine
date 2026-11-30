package com.ratskey.v2.ime

import java.text.BreakIterator
import java.util.Locale

/** A bounded text snapshot; never steps inside a grapheme, and reverses at either edge. */
internal class TrackpadBuffer(val text: String, val offset: Int, cursor: Int) {
    private val stops = graphemeStops(text)
    private val lines =
        mutableListOf(0).apply { text.forEachIndexed { index, c -> if (c == '\n') add(index + 1) } }
    private var index = nearestStop((cursor - offset).coerceIn(0, text.length))
    private var preferredColumn: Int? = null
    val position: Int
        get() = offset + stops[index]

    val end: Int
        get() = offset + text.length

    fun move(horizontal: Int, vertical: Int): Int {
        if (vertical != 0) {
            val line = lines.indexOfLast { it <= stops[index] }.coerceAtLeast(0)
            val column =
                preferredColumn ?: (index - nearestStop(lines[line])).also { preferredColumn = it }
            val target = (line + vertical).coerceIn(0, lines.lastIndex)
            val first = nearestStop(lines[target])
            val last =
                nearestStop(if (target < lines.lastIndex) lines[target + 1] - 1 else text.length)
            index = (first + column).coerceIn(first, last)
        }
        if (horizontal != 0) {
            index = (index + horizontal).coerceIn(0, stops.lastIndex)
            preferredColumn = null
        }
        return position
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
