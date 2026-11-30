package com.ratskey.engine

/** Platform-independent representation of one completed finger trajectory. */
data class GesturePoint(val x: Int, val y: Int)

class GestureKey(
    @JvmField val key: Char,
    @JvmField val index: Int,
    @JvmField val landmark: Boolean,
    @JvmField val timestamp: Long,
    @JvmField val neighbors: Map<Char, Float>,
    @JvmField val neighborDistances: FloatArray,
)

class GestureTrace(
    val tag: Int,
    val startTime: Long,
    val endTime: Long,
    val pathLength: Float,
    val path: List<GesturePoint>,
    @JvmField val keys: Array<GestureKey>,
    @JvmField val cover: BooleanArray,
    val capitalStart: Boolean = false,
    val capitalEnd: Boolean = false,
    val explicit: Char = '\u0000',
) {
    fun getKeys(): List<GestureKey> = keys.asList()
}

internal fun distance(a: GesturePoint, b: GesturePoint): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    return Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
}
