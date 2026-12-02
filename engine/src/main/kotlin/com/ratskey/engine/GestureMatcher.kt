package com.ratskey.engine

/**
 * Matches a word against concurrent finger trajectories. The original recursive search order, float
 * arithmetic, landmark constraints and tie-breaking are intentionally preserved; altering them
 * would change suggestions.
 */
class GestureMatcher(input: List<GestureTrace>) {
    companion object {
        const val NO_MATCH = -1_000_000
        private const val NO_PATH = 1024f
        private const val LIMIT = 32
        private const val ALPHABET = 256
    }

    private val traces = input.sortedWith { a, b -> a.startTime.compareTo(b.startTime) }
    private val keys = Array(ALPHABET) { KeyCoverage() }
    private val landmarks = HashSet<Char>()
    private val landmarkSeen = BooleanArray(ALPHABET)
    private val landmarkBuffer = CharArray(ALPHABET)
    // Fixed-depth scratch frames avoid allocating a new active-finger state for every search branch.
    private val stack = Array(LIMIT) { ActiveTraces() }
    private val distances = FloatArray(LIMIT * LIMIT)
    private val tags = IntArray(LIMIT * LIMIT)
    private val keyIndexes = IntArray(LIMIT * LIMIT)
    private val lengths = IntArray(LIMIT)

    private class KeyCoverage {
        var start = false
        var end = false
        var covered = false
        val landmarkTable = BooleanArray(ALPHABET)
        var landmarks = CharArray(0)
    }

    private class ActiveTraces {
        val traces = arrayOfNulls<GestureTrace>(LIMIT)
        val indexes = IntArray(LIMIT)
        val chars = ByteArray(LIMIT)
        var size = 0

        fun copyFrom(other: ActiveTraces) {
            size = other.size
            System.arraycopy(other.traces, 0, traces, 0, size)
            System.arraycopy(other.indexes, 0, indexes, 0, size)
            System.arraycopy(other.chars, 0, chars, 0, size)
        }

        fun pop(position: Int) {
            for (i in position until size - 1) {
                traces[i] = traces[i + 1]
                indexes[i] = indexes[i + 1]
                chars[i] = chars[i + 1]
            }
            size--
        }

        fun append(trace: GestureTrace, index: Int, char: Byte) {
            traces[size] = trace
            indexes[size] = index
            chars[size] = char
            size++
        }
    }

    init {
        require(traces.isNotEmpty()) { "A gesture must contain a completed trace" }
        val lastStart = traces.last().startTime
        for (trace in traces) {
            for (key in trace.keys) {
                for (neighbor in key.neighbors.keys) {
                    keys[neighbor.code].covered = true
                    if (key.landmark) keys[neighbor.code].landmarkTable[key.key.code] = true
                }
                if (key.landmark) landmarks.add(key.key)
            }
            if (trace.endTime > lastStart) {
                for (neighbor in trace.keys.last().neighbors.keys) keys[neighbor.code].end = true
            }
        }
        for (neighbor in traces.first().keys.first().neighbors.keys) keys[neighbor.code].start =
            true
        for (key in keys) {
            if (key.covered)
                key.landmarks =
                    key.landmarkTable.indices
                        .filter { key.landmarkTable[it] }
                        .map { it.toChar() }
                        .toCharArray()
        }
    }

    fun canStart(code: Int): Boolean = code in keys.indices && keys[code].start

    fun canEnd(code: Int): Boolean = code in keys.indices && keys[code].end

    fun matchWord(word: ByteArray, start: Int, end: Int, rank: Int): Int {
        if (end - start >= LIMIT || end <= start) return NO_MATCH
        for (i in start + 1 until end - 1) {
            if (!keys[word[i].toInt()].covered) return NO_MATCH
        }
        var landmarkCount = 0
        for (i in start until end) {
            for (landmark in keys[word[i].toInt()].landmarks) {
                if (!landmarkSeen[landmark.code]) {
                    landmarkSeen[landmark.code] = true
                    landmarkBuffer[landmarkCount++] = landmark
                }
            }
        }
        for (i in 0 until landmarkCount) landmarkSeen[landmarkBuffer[i].code] = false
        if (landmarkCount < landmarks.size) return NO_MATCH

        stack[0].size = 0
        val pathScore = search(word, start, end, 0, 0)
        if (pathScore == NO_PATH) return NO_MATCH
        val keyProbability = ProbabilityModel.keyError(lengths[0] + 1, distances[0] + pathScore)
        val lengthProbability = ProbabilityModel.lenError(lengthRatio())
        val score =
            (((1.0E8f * keyProbability) * lengthProbability).toDouble() /
                    Math.pow((rank + 1).toDouble(), 0.67))
                .toInt()
        return if (isOrdered()) score else score / 10
    }

    private fun popEarliestTrace(traceIndex: Int, active: ActiveTraces): Boolean {
        if (traceIndex >= traces.size) return false
        if (active.size == 0) return true
        var end = active.traces[0]!!.endTime
        for (i in 1 until active.size) end = minOf(end, active.traces[i]!!.endTime)
        if (traces[traceIndex].startTime <= end) return true
        for (i in 0 until active.size) {
            val trace = active.traces[i]!!
            if (trace.endTime == end && active.indexes[i] + 1 >= trace.keys.size) {
                active.pop(i)
                return popEarliestTrace(traceIndex, active)
            }
        }
        return false
    }

    private fun search(word: ByteArray, start: Int, end: Int, traceIndex: Int, depth: Int): Float {
        val active = stack[depth]
        if (start >= end) {
            if (traceIndex < traces.size) return NO_PATH
            for (i in 0 until active.size) {
                if (active.traces[i]!!.keys.size > active.indexes[i] + 1) return NO_PATH
            }
            lengths[depth] = 0
            return 0f
        }
        val char = word[start]
        val code = char.toInt()
        var score = NO_PATH
        for (i in 0 until active.size) {
            val trace = active.traces[i]!!
            if (!trace.cover[code]) continue
            val offset = if (char == active.chars[i]) 0 else 1
            val loopEnd = if (offset > 0) trace.keys.size else active.indexes[i] + 1
            for (j in active.indexes[i] + offset until loopEnd) {
                val key = trace.keys[j]
                val distance = key.neighborDistances[code]
                if (distance >= 0f) {
                    val next = stack[depth + 1]
                    next.copyFrom(active)
                    next.indexes[i] = j
                    next.chars[i] = char
                    var candidate = search(word, start + 1, end, traceIndex, depth + 1)
                    if (candidate != NO_PATH) {
                        val added = if (j > active.indexes[i]) 1 else 0
                        if (added == 1) candidate += distance
                        if (candidate < score) {
                            score = candidate
                            remember(depth, added, distance, trace.tag, j)
                        }
                    }
                }
                if (key.landmark && j > active.indexes[i]) break
            }
        }
        if (popEarliestTrace(traceIndex, active)) {
            val trace = traces[traceIndex]
            val distance = trace.keys[0].neighborDistances[code]
            if (distance >= 0f) {
                val next = stack[depth + 1]
                next.copyFrom(active)
                next.append(trace, 0, char)
                val candidate = search(word, start + 1, end, traceIndex + 1, depth + 1)
                if (candidate != NO_PATH && candidate + distance < score) {
                    remember(depth, 1, distance, trace.tag, 0)
                    return candidate + distance
                }
            }
        }
        return score
    }

    private fun remember(depth: Int, added: Int, distance: Float, tag: Int, keyIndex: Int) {
        val position = depth * LIMIT
        if (added == 1) {
            distances[position] = distance
            tags[position] = tag
            keyIndexes[position] = keyIndex
        }
        val count = lengths[depth + 1]
        lengths[depth] = count + added
        System.arraycopy(distances, position + LIMIT, distances, position + added, count)
        System.arraycopy(tags, position + LIMIT, tags, position + added, count)
        System.arraycopy(keyIndexes, position + LIMIT, keyIndexes, position + added, count)
    }

    private fun isOrdered(): Boolean {
        if (traces.size == 1 || lengths[0] == 0) return true
        var trace = traces[0]
        var timestamp = 0L
        for (i in 0 until lengths[0]) {
            var j = 0
            while (trace.tag != tags[i] && j < traces.size) trace = traces[j++]
            val key = trace.keys[keyIndexes[i]]
            if (key.timestamp < timestamp) return false
            timestamp = key.timestamp
        }
        return true
    }

    private fun lengthRatio(): Float {
        var pathLength = 0f
        var matchLength = 0f
        for (trace in traces) {
            pathLength += trace.pathLength
            var i = 0
            while (i < lengths[0]) {
                if (trace.tag == tags[i]) {
                    var previous = trace.path[trace.keys[keyIndexes[i]].index]
                    i++
                    while (i < lengths[0]) {
                        if (trace.tag == tags[i]) {
                            val point = trace.path[trace.keys[keyIndexes[i]].index]
                            matchLength += distance(previous, point)
                            previous = point
                        }
                        i++
                    }
                }
                i++
            }
        }
        return if (pathLength == 0f || matchLength == 0f) 1f else pathLength / matchLength
    }
}
