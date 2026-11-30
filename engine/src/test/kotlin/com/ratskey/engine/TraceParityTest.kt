package com.ratskey.engine

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class TraceParityTest {
    private val geometry =
        KeyboardGeometry(
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").flatMapIndexed { row, letters ->
                letters.mapIndexed { col, char ->
                    KeyGeometry(
                        char,
                        col * 50 + row * 15,
                        row * 50,
                        50,
                        50,
                        col == 0,
                        col == letters.lastIndex,
                        row == 0,
                        row == 2,
                    )
                }
            }
        )
    private val referenceGeometry =
        ReferenceKeyboard(geometry.keys.map { ReferenceKeyboard.Key(it) })

    @Test
    fun completedTrajectoriesAreExactlyEquivalent() {
        val random = Random(927)
        val fixtures =
            mutableListOf(
                listOf(GesturePoint(25, 25)),
                listOf(
                    GesturePoint(25, 25),
                    GesturePoint(125, 25),
                    GesturePoint(175, 75),
                    GesturePoint(100, 125),
                ),
                listOf(
                    GesturePoint(25, 25),
                    GesturePoint(125, 25),
                    GesturePoint(25, 25),
                    GesturePoint(125, 25),
                ),
            )
        repeat(100) {
            fixtures.add(
                List(random.nextInt(2, 14)) {
                    GesturePoint(random.nextInt(10, 440), random.nextInt(10, 145))
                }
            )
        }
        for ((id, samples) in fixtures.withIndex()) {
            val start = 100L
            val original = LegacyTrace(id, start, referenceGeometry, false, false)
            val modern = TraceBuilder(id, start, geometry)
            samples.forEachIndexed { i, point ->
                original.acquire(point.x.toFloat(), point.y.toFloat(), start + i * 20, true)
                modern.acquire(point.x.toFloat(), point.y.toFloat(), start + i * 20)
            }
            val end = start + samples.size * 20
            original.endTrace(end, false, false)
            val result = modern.finish(end)
            assertEquals(
                "path length $id",
                original.mPathLength.toBits(),
                result.pathLength.toBits(),
            )
            assertEquals("path $id", original.path.map { GesturePoint(it.x, it.y) }, result.path)
            assertEquals("key count $id", original.keys.size, result.keys.size)
            assertArrayEquals("cover $id", original.cover_table, result.cover)
            for (i in original.keys.indices) {
                val expected = original.keys[i]
                val actual = result.keys[i]
                assertEquals("key $id/$i", expected.key, actual.key)
                assertEquals(expected.index, actual.index)
                assertEquals(expected.timestamp, actual.timestamp)
                assertEquals(expected.landmark, actual.landmark)
                assertEquals(expected.neighbors, actual.neighbors)
                assertArrayEquals(expected.neighbor_table, actual.neighborDistances, 0f)
            }
        }
    }
}
