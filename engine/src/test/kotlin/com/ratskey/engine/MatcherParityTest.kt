package com.ratskey.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class MatcherParityTest {
    @Test
    fun compareOriginalAndKotlinAcrossOverlappingAndSequentialTraces() {
        val traces =
            listOf(
                listOf(trace(0, 0, 70, "cat")),
                listOf(trace(0, 0, 100, "ct"), trace(1, 20, 80, "a")),
                listOf(trace(0, 0, 30, "c"), trace(1, 40, 90, "at")),
                listOf(trace(0, 0, 100, "helo"), trace(1, 15, 50, "l")),
                listOf(trace(0, 0, 100, "ab"), trace(1, 10, 80, "cd")),
            )
        val candidates =
            listOf(
                "cat",
                "act",
                "cut",
                "cart",
                "at",
                "hello",
                "helo",
                "hell",
                "abcd",
                "acbd",
                "cadb",
                "abdc",
                "a",
                "a".repeat(32),
            )
        for (gesture in traces) {
            val original = LegacyMatcher(gesture.toMutableList())
            val modern = GestureMatcher(gesture)
            for (word in candidates) {
                val bytes = word.toByteArray()
                if (
                    original.mKeys[bytes.first().toInt()].isStart &&
                        original.mKeys[bytes.last().toInt()].isEnd
                ) {
                    for (rank in listOf(0, 1, 25, 1000)) {
                        assertEquals(
                            "gesture=${gesture.map { it.tag }} word=$word rank=$rank",
                            original.matchWord(bytes, 0, bytes.size, rank),
                            modern.matchWord(bytes, 0, bytes.size, rank),
                        )
                    }
                }
            }
        }
    }

    private fun trace(tag: Int, start: Long, end: Long, letters: String): GestureTrace {
        val points = letters.mapIndexed { i, _ -> GesturePoint(i * 20, tag * 12) }
        val cover = BooleanArray(256)
        val keys =
            letters
                .mapIndexed { i, c ->
                    val neighbors = linkedMapOf(c to 0.02f, 'u' to 0.15f)
                    val table = FloatArray(256) { -1f }
                    neighbors.forEach { (char, value) ->
                        table[char.code] = value
                        cover[char.code] = true
                    }
                    GestureKey(
                        c,
                        i,
                        i == 0 || i == letters.lastIndex,
                        start + (end - start) * i / maxOf(1, letters.lastIndex),
                        neighbors,
                        table,
                    )
                }
                .toTypedArray()
        return GestureTrace(tag, start, end, (letters.length - 1) * 20f, points, keys, cover)
    }
}
