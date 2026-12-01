package com.ratskey.v2.test

import android.app.Instrumentation
import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import com.ratskey.engine.GestureTrace
import com.ratskey.engine.RankedLexicon
import com.ratskey.engine.TraceBuilder
import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.ime.ShiftMode
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.GestureKeyboardView
import com.ratskey.v2.ui.TouchBatch

/**
 * Deterministic direct replay through the real Android touch adapter. No sleeps, editor focus,
 * touch injection scheduling, or physical device are required. The live IME suite independently
 * verifies editor commits, candidates and formatting through Android's actual InputConnection.
 */
internal object MotionReplayAudit {
    private data class Point(val x: Float, val y: Float) {
        fun toward(other: Point, fraction: Float) =
            Point(x + (other.x - x) * fraction, y + (other.y - y) * fraction)
    }

    private data class Frame(val time: Long, val pointers: List<Pair<Int, Point>>)

    private class Receiver : GestureKeyboardView.Events {
        val batches = mutableListOf<TouchBatch>()
        override fun capital() = false
        override fun shiftMode() = ShiftMode.OFF
        override fun canRecognize() = true
        override fun onBatch(batch: TouchBatch) { batches.add(batch) }
        override fun onModifier(code: Int) = error("Unexpected modifier $code")
        override fun onLongPress(key: PositionedKey, capital: Boolean) = false
    }

    private class Fixture(context: Context, val layouts: LayoutRepository) {
        val receiver = Receiver()
        private val language = layouts.language("en")
        val view = GestureKeyboardView(context, layouts, receiver, previewHeightDp = 220)
        init {
            view.showLayout(language.layout, language.alpha)
            size(1080)
        }

        fun size(width: Int) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        }

        fun point(char: Char): Point {
            val layout = layouts.build(language.layout, view.width, view.height / layouts.rowCount(language.layout))
            val key = layout.keys.first { it.spec.code == char.code }.geometry
            return Point(key.x + key.width / 2f, key.y + key.height / 2f)
        }

        fun dispatch(action: Int, frame: Frame, vararg later: Frame, down: Long = 10_000L) {
            val ids = frame.pointers.map { it.first }
            val props = ids.map { pointerId ->
                MotionEvent.PointerProperties().apply {
                    id = pointerId
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }.toTypedArray()
            fun coordinates(next: Frame): Array<MotionEvent.PointerCoords> {
                check(next.pointers.map { it.first } == ids)
                return next.pointers.map { (_, point) ->
                    MotionEvent.PointerCoords().apply {
                        x = point.x
                        y = point.y
                        pressure = 1f
                        size = 1f
                    }
                }.toTypedArray()
            }
            val event = MotionEvent.obtain(
                down, down + frame.time, action, ids.size, props, coordinates(frame), 0, 0,
                1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            try {
                later.forEach { event.addBatch(down + it.time, coordinates(it), 0) }
                check(event.historySize == later.size)
                check(view.onTouchEvent(event))
            } finally {
                event.recycle()
            }
        }

        fun tap(pointer: Int, point: Point, down: Long) {
            dispatch(MotionEvent.ACTION_DOWN, Frame(0, listOf(pointer to point)), down = down)
            dispatch(MotionEvent.ACTION_UP, Frame(15, listOf(pointer to point)), down = down)
        }
    }

    private fun compareTrace(expected: GestureTrace, actual: GestureTrace) {
        check(expected.tag == actual.tag)
        check(expected.startTime == actual.startTime && expected.endTime == actual.endTime)
        check(expected.path == actual.path) { "Wrong pointer path: ${actual.path}" }
        check(expected.pathLength == actual.pathLength)
        check(expected.cover.contentEquals(actual.cover))
        check(expected.capitalStart == actual.capitalStart && expected.capitalEnd == actual.capitalEnd)
        check(expected.explicit == actual.explicit)
        check(expected.keys.size == actual.keys.size)
        expected.keys.zip(actual.keys).forEach { (a, b) ->
            check(a.key == b.key && a.index == b.index && a.landmark == b.landmark)
            check(a.timestamp == b.timestamp && a.neighbors == b.neighbors)
            check(a.neighborDistances.contentEquals(b.neighborDistances))
        }
    }

    fun run(instrumentation: Instrumentation, report: StringBuilder) {
        val context = instrumentation.targetContext
        val layouts = LayoutRepository(context)
        val language = layouts.language("en")
        val engine = context.assets.open("dictionaries/${language.dictionary}").reader().use {
            WordRecognitionEngine(RankedLexicon.read(it, language.rules.mapping), language.rules)
        }
        for (releaseFirst in listOf(17, 3)) {
            lateinit var expected: List<GestureTrace>
            lateinit var observed: List<GestureTrace>
            instrumentation.runOnMainSync {
                val f = Fixture(context, layouts)
                val c = f.point('c')
                val t = f.point('t')
                val a = f.point('a')
                val s = f.point('s')
                try {
                    // Sparse, non-index pointer IDs; a motion packet carries three historical
                    // samples while the order of pointer indices is reversed from the DOWN event.
                    f.dispatch(MotionEvent.ACTION_DOWN, Frame(0, listOf(17 to c)))
                    f.dispatch(
                        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        Frame(20, listOf(17 to c, 3 to a)),
                    )
                    val moves = listOf(.25f, .5f, .75f, 1f).mapIndexed { index, fraction ->
                        Frame(35L + index * 15, listOf(3 to a.toward(s, fraction), 17 to c.toward(t, fraction)))
                    }
                    f.dispatch(
                        MotionEvent.ACTION_MOVE, moves.first(),
                        *moves.drop(1).toTypedArray(),
                    )
                    val last = moves.last().pointers
                    val firstIndex = last.indexOfFirst { it.first == releaseFirst }
                    f.dispatch(
                        MotionEvent.ACTION_POINTER_UP or (firstIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        Frame(95, last),
                    )
                    check(f.receiver.batches.isEmpty()) { "A swipe committed before the final finger released" }
                    f.dispatch(MotionEvent.ACTION_UP, Frame(115, last.filterNot { it.first == releaseFirst }))
                    val batch = f.receiver.batches.single()
                    check(batch.gesture && batch.traces.size == 2 && batch.taps.size == 2)
                    check(batch.taps.map { it.key.spec.code.toChar() } ==
                        if (releaseFirst == 17) listOf('c', 'a') else listOf('a', 'c'))
                    observed = batch.traces
                    // Build the oracle with each finger's coordinates in isolation. No adapter,
                    // pointer-ID routing or release-order handling is shared with the replay.
                    val geo = checkNotNull(f.view.recognitionGeometry)
                    expected = listOf(17 to c, 3 to a).mapIndexed { tag, (id, start) ->
                        val relativeStart = if (tag == 0) 0L else 20L
                        val end = if (id == releaseFirst) 95L else 115L
                        TraceBuilder(tag, 10_000 + relativeStart, geo).apply {
                            acquire(start.x, start.y, 10_000 + relativeStart)
                            moves.forEach { move ->
                                val p = move.pointers.first { it.first == id }.second
                                acquire(p.x, p.y, 10_000 + move.time)
                            }
                            val p = last.first { it.first == id }.second
                            acquire(p.x, p.y, 10_000 + end)
                        }.finish(10_000 + end)
                    }
                    expected.zip(observed).forEach { (a, b) -> compareTrace(a, b) }
                } finally {
                    f.view.resetTouches()
                }
            }
            val candidates = engine.analyze(expected).candidates
            check(candidates.isNotEmpty()) { "Motion fixture must exercise successful recognition" }
            check(engine.analyze(observed).candidates == candidates) { "Ordered candidates changed" }
            report.appendLine("PASS MotionEvent history, independent moving pointers and release order $releaseFirst; ordered candidates and traces match")
        }

        instrumentation.runOnMainSync {
            val f = Fixture(context, layouts)
            try {
                val a = f.point('a')
                val b = f.point('b')
                f.dispatch(MotionEvent.ACTION_DOWN, Frame(0, listOf(17 to a)))
                f.dispatch(
                    MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Frame(10, listOf(17 to a, 3 to b)),
                )
                f.dispatch(MotionEvent.ACTION_POINTER_UP, Frame(20, listOf(17 to a, 3 to b)))
                check(f.receiver.batches.single().taps.single().key.spec.code == 'a'.code)
                f.dispatch(MotionEvent.ACTION_UP, Frame(30, listOf(3 to b)))
                check(f.receiver.batches.flatMap { it.taps }.map { it.key.spec.code } ==
                    listOf('a'.code, 'b'.code))
                check(f.receiver.batches.none { it.gesture })

                f.receiver.batches.clear()
                f.tap(17, a, 11_000)
                f.tap(3, b, 11_020)
                f.tap(17, a, 11_040)
                check(f.receiver.batches.flatMap { it.taps }.map { it.key.spec.code } ==
                    listOf('a'.code, 'b'.code, 'a'.code))
                check(f.receiver.batches.none { it.gesture })
            } finally {
                f.view.resetTouches()
            }
        }
        report.appendLine("PASS MotionEvent overlapping and rapid alternating taps emit once per release")

        instrumentation.runOnMainSync {
            for (reset in listOf("cancel", "resize", "layout")) {
                val f = Fixture(context, layouts)
                try {
                    val c = f.point('c')
                    val t = f.point('t')
                    val a = f.point('a')
                    f.dispatch(MotionEvent.ACTION_DOWN, Frame(0, listOf(17 to c)))
                    f.dispatch(
                        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        Frame(10, listOf(17 to c, 3 to a)),
                    )
                    f.dispatch(MotionEvent.ACTION_MOVE, Frame(25, listOf(17 to c.toward(t, .5f), 3 to a)),
                        Frame(40, listOf(17 to t, 3 to a)))
                    f.dispatch(MotionEvent.ACTION_POINTER_UP, Frame(50, listOf(17 to t, 3 to a)))
                    check(f.receiver.batches.isEmpty())
                    when (reset) {
                        "cancel" -> f.dispatch(MotionEvent.ACTION_CANCEL, Frame(60, listOf(3 to a)))
                        "resize" -> { f.size(840); f.dispatch(MotionEvent.ACTION_UP, Frame(60, listOf(3 to a))) }
                        "layout" -> {
                            f.view.showLayout("kbd_qwertz_all", "kbd_qwertz_alpha")
                            f.dispatch(MotionEvent.ACTION_UP, Frame(60, listOf(3 to a)))
                            f.view.showLayout(language.layout, language.alpha)
                        }
                    }
                    check(f.receiver.batches.isEmpty()) { "$reset emitted an unfinished gesture" }
                    f.tap(17, f.point('b'), 11_000)
                    val batch = f.receiver.batches.single()
                    check(!batch.gesture && batch.taps.single().key.spec.code == 'b'.code)
                    check(batch.traces.size == 1 && batch.traces.single().keys.single().key == 'b')
                } finally {
                    f.view.resetTouches()
                }
            }
        }
        report.appendLine("PASS MotionEvent cancellation, geometry resize and layout change discard unfinished and completed gesture traces")
    }
    /** Replays the same two-finger path and draw operations for every decorative style. */
    fun runTrailStyles(instrumentation: Instrumentation, report: StringBuilder) {
        val context = instrumentation.targetContext
        val layouts = LayoutRepository(context)
        val language = layouts.language("en")
        val engine = context.assets.open("dictionaries/${language.dictionary}").reader().use {
            WordRecognitionEngine(RankedLexicon.read(it, language.rules.mapping), language.rules)
        }
        var baseline: List<GestureTrace>? = null
        var expectedTaps: List<Int>? = null
        var baselineCandidates: List<com.ratskey.engine.WordCandidate>? = null
        for (style in com.ratskey.v2.data.TrailStyle.entries) {
            lateinit var observed: List<GestureTrace>
            lateinit var taps: List<Int>
            instrumentation.runOnMainSync {
                val f = Fixture(context, layouts)
                val theme = com.ratskey.v2.data.KeyboardTheme.carbon()
                val appearance = theme.appearance
                f.view.theme = theme.copy(appearance = appearance.copy(
                    firstTrail = appearance.firstTrail.copy(style = style, glyph = "✨|🐾", glow = 55),
                    secondTrail = appearance.secondTrail.copy(style = style, glyph = "A|B", glow = 25),
                ))
                val bitmap = android.graphics.Bitmap.createBitmap(f.view.width, f.view.height,
                    android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                val c = f.point('c')
                val t = f.point('t')
                val a = f.point('a')
                val s = f.point('s')
                try {
                    f.dispatch(MotionEvent.ACTION_DOWN, Frame(0, listOf(17 to c)))
                    f.dispatch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        Frame(20, listOf(17 to c, 3 to a)))
                    val frames = listOf(.25f, .5f, .75f, 1f).mapIndexed { index, fraction ->
                        Frame(35L + index * 15, listOf(3 to a.toward(s, fraction), 17 to c.toward(t, fraction)))
                    }
                    f.dispatch(MotionEvent.ACTION_MOVE, frames.first(), *frames.drop(1).toTypedArray())
                    f.view.draw(canvas)
                    val last = frames.last().pointers
                    f.dispatch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        Frame(95, last))
                    f.view.draw(canvas)
                    check(f.receiver.batches.isEmpty())
                    f.dispatch(MotionEvent.ACTION_UP, Frame(115, last.filterNot { it.first == 17 }))
                    f.view.draw(canvas)
                    val batch = f.receiver.batches.single()
                    check(batch.gesture && batch.traces.size == 2)
                    observed = batch.traces
                    taps = batch.taps.map { it.key.spec.code }
                } finally {
                    f.view.resetTouches()
                    bitmap.recycle()
                }
            }
            val candidates = engine.analyze(observed).candidates
            check(candidates.isNotEmpty()) { "Style replay must exercise successful recognition" }
            if (baseline == null) {
                baseline = observed
                expectedTaps = taps
                baselineCandidates = candidates
            } else {
                check(observed.size == checkNotNull(baseline).size)
                checkNotNull(baseline).zip(observed).forEach { (a, b) -> compareTrace(a, b) }
                check(expectedTaps == taps && baselineCandidates == candidates) { "Decorative style $style changed input" }
            }
        }
        report.appendLine("PASS all nine decorative trail styles preserve two-pointer traces, taps and ordered candidates")
    }

}
