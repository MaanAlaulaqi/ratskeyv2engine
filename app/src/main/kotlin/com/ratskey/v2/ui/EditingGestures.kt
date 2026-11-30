package com.ratskey.v2.ui

import kotlin.math.abs

/** Directional shortcuts operate on function keys, independently of word recognition. */
internal object EditingGestures {
    private enum class Direction {
        NONE,
        LEFT,
        LEFT_UP,
        UP,
        RIGHT_UP,
        RIGHT,
        OTHER,
    }

    private fun direction(dx: Float, dy: Float, unit: Float): Direction {
        if (dx * dx + dy * dy < unit * unit / 2f) return Direction.NONE
        val x =
            when {
                dx * 2.4f >= abs(dy) -> 1
                -dx * 2.4f >= abs(dy) -> -1
                else -> 0
            }
        val y =
            when {
                -dy * 2.4f >= abs(dx) -> 1
                dy * 2.4f >= abs(dx) -> -1
                else -> 0
            }
        return when (y * 10 + x) {
            -1 -> Direction.LEFT
            9 -> Direction.LEFT_UP
            10 -> Direction.UP
            11 -> Direction.RIGHT_UP
            1 -> Direction.RIGHT
            else -> Direction.OTHER
        }
    }

    fun punctuation(dx: Float, dy: Float, unit: Float): Char =
        when (direction(dx, dy, unit)) {
            Direction.LEFT -> ','
            Direction.LEFT_UP -> '\''
            Direction.UP -> '?'
            Direction.RIGHT_UP -> '"'
            Direction.RIGHT -> '!'
            else -> '.'
        }

    fun deletesWord(dx: Float, dy: Float, unit: Float): Boolean =
        direction(dx, dy, unit) in setOf(Direction.LEFT, Direction.RIGHT)
}
