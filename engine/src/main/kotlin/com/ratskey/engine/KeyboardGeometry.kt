package com.ratskey.engine

import kotlin.math.abs

/** Coordinates use the same integer pixel grid as the source engine. */
data class KeyGeometry(
    val token: Char,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val leftEdge: Boolean = false,
    val rightEdge: Boolean = false,
    val topEdge: Boolean = false,
    val bottomEdge: Boolean = false,
) {
    fun contains(point: GesturePoint): Boolean =
        (point.x >= x || leftEdge) &&
            (point.x < x + width || rightEdge) &&
            (point.y >= y || topEdge) &&
            (point.y < y + height || bottomEdge)
}

class KeyboardGeometry(val keys: List<KeyGeometry>) {
    init {
        require(keys.isNotEmpty())
        require(keys.all { it.width > 0 && it.height > 0 })
    }

    fun corrected(x: Float, y: Float): GesturePoint =
        GesturePoint(x.toInt(), maxOf(0, y.toInt() - keys.first().height / 5))

    fun hit(point: GesturePoint): KeyGeometry =
        keys.firstOrNull { it.contains(point) }
            ?: keys.minBy { key ->
                val dx = key.x + key.width / 2 - point.x
                val dy = key.y + key.height / 2 - point.y
                dx * dx + dy * dy
            }

    fun key(token: Char): KeyGeometry? = keys.firstOrNull { it.token == token }

    internal fun pointDistance(key: KeyGeometry, point: GesturePoint): Float {
        val normal = ((maxOf(key.width, key.height).toFloat() - key.width) / 3f) + key.width
        val dx = ((point.x - key.x) - key.width / 2f) / normal
        val dy = ((point.y - key.y) - key.height / 2f) / key.height
        return Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    }

    internal fun segmentDistance(key: KeyGeometry, a: GesturePoint, b: GesturePoint): Float {
        val normal = ((maxOf(key.width, key.height).toFloat() - key.width) / 3f) + key.width
        val ax = a.x / normal
        val ay = (a.y / key.height).toFloat() // Original integer division, not a typo.
        val bx = b.x / normal
        val by = (b.y / key.height).toFloat()
        val px = (key.x + key.width / 2f) / normal
        val py = (key.y + key.height / 2f) / key.height
        val length = Math.sqrt(((bx - ax) * (bx - ax) + (by - ay) * (by - ay)).toDouble())
        return (abs((px - ax) * (by - ay) - (py - ay) * (bx - ax)).toDouble() / length).toFloat()
    }

    internal fun splitSegment(a: GesturePoint, b: GesturePoint): List<GesturePoint> {
        val first = hit(a)
        if (first === hit(b) || distance(a, b) < 2f) return listOf(a, b)
        val dx = b.x - a.x
        val dy = b.y - a.y
        val steps = maxOf(abs(dx), abs(dy))
        var inside = 0
        var outside = steps
        var lastInside = a
        var firstOutside = b
        while (outside - inside > 1) {
            val mid = inside + (outside - inside) / 2
            val ratio = mid.toDouble() / steps
            val sample =
                GesturePoint(
                    a.x + Math.round(dx * ratio).toInt(),
                    a.y + Math.round(dy * ratio).toInt(),
                )
            if (hit(sample) === first) {
                inside = mid
                lastInside = sample
            } else {
                outside = mid
                firstOutside = sample
            }
        }
        return listOf(a, lastInside, firstOutside, b)
    }
}

internal fun interpolate(a: GesturePoint, b: GesturePoint, ratio: Float): GesturePoint =
    when {
        ratio > 0.999f -> b
        ratio < 0.001f -> a
        else ->
            GesturePoint(((b.x - a.x) * ratio + a.x).toInt(), ((b.y - a.y) * ratio + a.y).toInt())
    }

internal fun angle(a: GesturePoint, b: GesturePoint): Float {
    var dx = (b.x - a.x).toDouble()
    val dy = (b.y - a.y).toDouble()
    if (dx == 0.0) dx = 1.0E-4
    var result = Math.atan(abs(dy / dx))
    if (dx < 0) result = Math.PI - result
    if (dy < 0) result = 2 * Math.PI - result
    return result.toFloat()
}
