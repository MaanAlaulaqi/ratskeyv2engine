package com.ratskey.engine

import kotlin.math.abs

/** Stateful sample accumulator; each finger owns one instance. */
class TraceBuilder(
    val tag: Int,
    val startTime: Long,
    private val keyboard: KeyboardGeometry,
    val capitalStart: Boolean = false,
) {
    private class MutableKey(
        val token: Char,
        var index: Int,
        var landmark: Boolean,
        val timestamp: Long,
        var neighbors: MutableMap<Char, Float> = HashMap(),
    )

    private val first = keyboard.keys.first()
    private val landmarkExtra = first.width.toFloat()
    private val landmarkLength = first.height * 1.1f
    private val landmarkDistance = (Math.sqrt(2.0) * landmarkLength / 2.0).toFloat() * 1.1f
    private val landmarkSpacing = first.height
    private val keyThreshold = first.width * 3 / 10
    val minimumPathLength = (first.width * 5 / 10).toFloat()
    private val path = ArrayList<GesturePoint>()
    private val times = ArrayList<Long>()
    private val pending = ArrayList<Pair<GesturePoint, Long>>()
    private val keys = ArrayList<MutableKey>()
    private lateinit var currentKey: KeyGeometry
    private var timestamp = 0L
    private var pixels = 0
    private var neighbors: MutableMap<Char, Float> = HashMap()
    private var landmark = 0
    private var landmarkStart = 1
    private var pathLength = 0f
    private var completed = false
    val isSweep: Boolean
        get() = keys.size > 1

    internal val lastAcceptedPoint: GesturePoint?
        get() = path.lastOrNull()

    fun acquire(x: Float, y: Float, time: Long, correct: Boolean = true) {
        check(!completed)
        val point = if (correct) keyboard.corrected(x, y) else GesturePoint(x.toInt(), y.toInt())
        if (keys.isEmpty()) {
            currentKey = keyboard.hit(point)
            keys.add(MutableKey(currentKey.token, 0, true, time))
            timestamp = time
            path.add(point)
            times.add(time)
            return
        }
        // Hold a possible reversal briefly: a confirmed corner is a landmark candidate,
        // whereas transient coordinate noise should not create an extra key crossing.
        if (pending.isEmpty()) {
            if (isPathEvent(point, confirmed = false)) pending.add(point to time)
            else appendPoint(point, time)
            return
        }
        pending.add(point to time)
        if (time >= times.last() + 100) flushPending()
        if (isPathEvent(point, confirmed = true)) {
            pending.clear()
            appendPoint(point, time)
        }
    }

    private fun flushPending() {
        for ((point, time) in pending) appendPoint(point, time)
        pending.clear()
    }

    private fun isPathEvent(point: GesturePoint, confirmed: Boolean): Boolean {
        if (path.size < 2) return false
        val a = path[path.lastIndex - 1]
        val b = path.last()
        if (distance(a, b) < 3f || distance(b, point) < 3f) return false
        val reversal = abs(abs(angle(a, b) - angle(b, point)).toDouble() - Math.PI)
        return if (confirmed) reversal > Math.PI / 2 else reversal < 0.3
    }

    private fun findLandmark(): Boolean {
        if (path.size < 3) return false
        val a = path[path.size - 3]
        val b = path[path.size - 2]
        val d = distance(a, b)
        for (i in 1..3) {
            val step = i * (landmarkLength / 4f)
            if (step > d) break
            if (findLandmarkAt(interpolate(a, b, step / d))) return true
        }
        return findLandmarkAt(b)
    }

    private fun findLandmarkAt(point: GesturePoint): Boolean {
        var previous = point
        var length = 0
        for (i in path.size - 3 downTo landmarkStart) {
            val sample = path[i]
            val d = distance(previous, sample)
            if (length + d < landmarkLength) {
                length = (length + d).toInt()
                previous = sample
            } else {
                val target = interpolate(previous, sample, (landmarkLength - length) / d)
                if (distance(point, target) > landmarkDistance) return false
                var best = 0
                var max = 0f
                for (j in path.size - 3 downTo i + 1) {
                    val sum = distance(point, path[j]) + distance(target, path[j])
                    if (max < sum) {
                        max = sum
                        best = j
                    }
                }
                if (distance(path[landmark], path[best]) < landmarkSpacing) return false
                landmarkStart = path.size
                landmark = best
                return true
            }
        }
        return false
    }

    private fun appendPoint(point: GesturePoint, time: Long) {
        if (path.last() == point) return
        path.add(point)
        times.add(time)
        val foundLandmark = findLandmark()
        var previous = path[path.lastIndex - 1]
        pathLength += distance(previous, point)
        while (true) {
            val split = keyboard.splitSegment(previous, point)
            val next = split[1]
            val key = keyboard.hit(previous)
            val nearby = pointNeighbors(previous, 1f)
            mergeNeighbors(nearby, pointNeighbors(next, 1f))
            val d = keyboard.segmentDistance(key, previous, next)
            if (!nearby.containsKey(key.token) || nearby.getValue(key.token) > d)
                nearby[key.token] = d
            if (keys.last().token != key.token) {
                if (key !== currentKey) {
                    currentKey = key
                    timestamp = time
                    neighbors = HashMap()
                }
                pixels = (pixels + distance(previous, next)).toInt()
                mergeNeighbors(neighbors, nearby)
                if (pixels >= keyThreshold) {
                    keys.add(MutableKey(key.token, path.lastIndex, false, timestamp, neighbors))
                    pixels = 0
                    neighbors = HashMap()
                }
            } else {
                mergeNeighbors(keys.last().neighbors, nearby)
            }
            if (split.size == 2) break
            previous = split[2]
        }
        if (foundLandmark) {
            val token = keyboard.hit(path[landmark]).token
            var i = keys.lastIndex
            while (keys[i].index > landmark) i--
            when {
                keys[i].token != token && i == keys.lastIndex -> {
                    keys.add(MutableKey(token, landmark, true, timestamp, neighbors))
                    pixels = 0
                    neighbors = HashMap()
                }
                keys[i].token == token -> {
                    keys[i].landmark = true
                    keys[i].index = landmark
                }
                keys[i + 1].token == token -> {
                    keys[i + 1].landmark = true
                    keys[i + 1].index = landmark
                }
                else -> {
                    keys[i].landmark = true
                    keys[i].index = landmark
                }
            }
        }
    }

    private fun pointNeighbors(point: GesturePoint, threshold: Float): MutableMap<Char, Float> =
        HashMap<Char, Float>().apply {
            for (key in keyboard.keys) {
                val d = keyboard.pointDistance(key, point)
                if (d <= threshold) put(key.token, d / threshold)
            }
        }

    private fun trajectoryNeighbors(index: Int): MutableMap<Char, Float> {
        val point = path[index]
        var previous = point
        var length = 0
        for (i in index - 1 downTo 0) {
            val sample = path[i]
            val d = distance(previous, sample)
            if (length + d < landmarkExtra) {
                length = (length + d).toInt()
                previous = sample
            } else {
                val target = interpolate(previous, sample, (landmarkExtra - length) / d)
                if (distance(point, target) < landmarkExtra.toDouble() / 1.5) break
                val projected =
                    GesturePoint(point.x + (point.x - target.x), point.y + (point.y - target.y))
                val original = pointNeighbors(point, 2f)
                val projection = pointNeighbors(projected, 2f)
                val result = HashMap<Char, Float>()
                for ((char, value) in original) {
                    val other = projection[char]
                    val adjusted =
                        if (other != null && other <= value) (value + other) / 2f else value
                    if (adjusted < 0.5f) result[char] = 2f * adjusted
                }
                return result
            }
        }
        return pointNeighbors(point, 1f)
    }

    private fun mergeNeighbors(target: MutableMap<Char, Float>, source: Map<Char, Float>) {
        for ((char, d) in source) if (!target.containsKey(char) || target.getValue(char) > d)
            target[char] = d
    }

    fun finish(
        endTime: Long,
        trimToLast: Boolean = false,
        capitalEnd: Boolean = false,
        explicit: Char = '\u0000',
    ): GestureTrace {
        check(!completed)
        check(keys.isNotEmpty())
        flushPending()
        completed = true
        if (currentKey.token != keys.last().token) {
            keys.add(MutableKey(currentKey.token, path.lastIndex, true, timestamp, neighbors))
        } else {
            keys.last().landmark = true
            keys.last().index = path.lastIndex
        }
        if (trimToLast) {
            pathLength = 0f
            while (keys.size > 1) keys.removeAt(0)
        }
        if (keys.size == 2 && pathLength < minimumPathLength) keys.removeAt(keys.lastIndex)
        val cover = BooleanArray(256)
        val completedKeys =
            keys
                .map { key ->
                    if (key.landmark) key.neighbors = trajectoryNeighbors(key.index)
                    val table = FloatArray(256) { -1f }
                    key.neighbors.forEach { (char, d) ->
                        table[char.code] = d
                        cover[char.code] = true
                    }
                    GestureKey(
                        key.token,
                        key.index,
                        key.landmark,
                        key.timestamp,
                        key.neighbors.toMap(),
                        table,
                    )
                }
                .toTypedArray()
        return GestureTrace(
            tag,
            startTime,
            endTime,
            pathLength,
            path.toList(),
            completedKeys,
            cover,
            capitalStart,
            capitalEnd,
            explicit,
        )
    }
}
