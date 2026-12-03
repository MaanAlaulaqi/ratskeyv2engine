package com.ratskey.v2.ime

import android.annotation.TargetApi
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.TextBoundsInfo
import android.view.inputmethod.TextBoundsInfoResult
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * Owns only one active drag. Selection is changed directly, never through navigation key events.
 */
internal class CursorTrackpad(
    private val connection: () -> InputConnection?,
    private val spatialEnabled: Boolean = TrackpadGeometryPolicy.useRemoteBounds(Build.VERSION.SDK_INT),
    private val select: (Int, Int) -> Boolean,
) {
    private var buffer: TrackpadBuffer? = null
    val active: Boolean
        get() = buffer != null

    private var editor: InputConnection? = null
    private var generation = 0
    private var spatial: Spatial? = null
    private var moved = false
    private var requested = false
    private var monitoring = false
    private var selecting = false
    private var selectionAnchor: Int? = null
    private var remainderX = 0f
    private var remainderY = 0f
    private val executor = Executor { Handler(Looper.getMainLooper()).post(it) }

    fun begin(): Boolean {
        end()
        val current = connection() ?: return false
        val snapshot = try { snapshot(current) } catch (_: RuntimeException) { null } ?: return false
        if (connection() !== current) return false
        buffer = snapshot
        editor = current
        if (Build.VERSION.SDK_INT >= 34 && spatialEnabled) {
            // Bounds are an optional optimization; an unsupported remote query must
            // not cancel the bounded relative-motion fallback.
            try { requestAnchor(current) } catch (_: RuntimeException) { }
        }
        return true
    }

    private fun snapshot(editor: InputConnection): TrackpadBuffer? {
        if (Build.VERSION.SDK_INT >= 31) {
            val surrounding = editor.getSurroundingText(4096, 4096, 0)
            if (
                surrounding != null &&
                    surrounding.offset >= 0 &&
                    surrounding.selectionEnd in 0..surrounding.text.length
            ) {
                return TrackpadBuffer(
                    surrounding.text.toString(),
                    surrounding.offset,
                    surrounding.offset + surrounding.selectionEnd,
                )
            }
        }
        val extracted =
            editor.getExtractedText(
                ExtractedTextRequest().apply {
                    hintMaxChars = 8192
                    hintMaxLines = 128
                },
                0,
            ) ?: return null
        val text = extracted.text?.toString() ?: return null
        if (extracted.startOffset < 0 || extracted.selectionEnd !in 0..text.length) return null
        return TrackpadBuffer(
            text,
            extracted.startOffset,
            extracted.startOffset + extracted.selectionEnd,
        )
    }

    @TargetApi(34)
    private fun requestAnchor(editor: InputConnection) {
        monitoring = editor.requestCursorUpdates(
            InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR,
            InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER or
                InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS or
                InputConnection.CURSOR_UPDATE_FILTER_VISIBLE_LINE_BOUNDS,
        )
    }

    @TargetApi(34)
    fun anchor(info: CursorAnchorInfo) {
        if (Build.VERSION.SDK_INT < 34 || !spatialEnabled || !monitoring || moved || requested) return
        val snapshot = buffer ?: return
        val current = editor ?: return
        if (info.selectionEnd != snapshot.position || info.selectionStart != snapshot.position)
            return
        val point =
            floatArrayOf(
                info.insertionMarkerHorizontal,
                (info.insertionMarkerTop + info.insertionMarkerBottom) / 2,
            )
        if (!point.all { it.isFinite() }) return
        val visible = info.visibleLineBounds
        if (visible.isEmpty()) return
        val area = RectF(visible.first())
        visible.drop(1).forEach { area.union(it) }
        info.matrix.mapRect(area)
        info.matrix.mapPoints(point)
        if (area.isEmpty || area.height() <= .2f) return
        requested = true
        val token = generation
        try {
            current.requestTextBoundsInfo(area, executor) { result ->
                if (
                    token != generation ||
                        moved || connection() !== current ||
                        result.resultCode != TextBoundsInfoResult.CODE_SUCCESS
                )
                    return@requestTextBoundsInfo
                // This callback runs asynchronously; the request's try/catch does
                // not protect geometry or segment access on a later main-loop turn.
                try {
                    val bounds = result.textBoundsInfo ?: return@requestTextBoundsInfo
                    val matrix = Matrix().also(bounds::getMatrix)
                    val inverse = Matrix()
                    if (matrix.invert(inverse)) {
                        val finder = bounds.lineSegmentFinder
                        val starts = mutableListOf<Int>()
                        val first = finder.previousStartBoundary(bounds.startIndex + 1)
                        if (first >= 0) starts.add(first)
                        var next = finder.nextStartBoundary(bounds.startIndex)
                        while (next in 0 until bounds.endIndex) {
                            if (starts.lastOrNull()?.let { next <= it } == true) break
                            starts.add(next)
                            next = finder.nextStartBoundary(next)
                        }
                        snapshot.addVisualLines(starts, bounds.startIndex, bounds.endIndex)
                        spatial = Spatial(bounds, inverse, area, point[0], point[1])
                    }
                } catch (_: RuntimeException) {
                    // Optional geometry must never interrupt relative tracking.
                    spatial = null
                }
            }
        } catch (_: RuntimeException) {
            // Keep relative cursor motion available if the editor rejects bounds.
        }
    }

    fun move(dx: Float, dy: Float, density: Float): Boolean {
        val snapshot = buffer ?: return false
        if (connection() !== editor) {
            end()
            return false
        }
        if (dx == 0f && dy == 0f) return false
        val previous = snapshot.position
        val layout = spatial
        remainderX += dx
        remainderY += dy
        val horizontal = (remainderX / (12 * density)).toInt()
        val vertical = (remainderY / (28 * density)).toInt()
        if (Build.VERSION.SDK_INT >= 34 && layout != null) {
            // A primarily vertical second-finger drag must advance by lines,
            // not be trapped by a same-line spatial hit on a short/wrapped line.
            if (selecting && abs(remainderY) > abs(remainderX) * 2f) {
                if (vertical == 0) return false
                moved = true
                spatial = null
                remainderX = 0f
                remainderY -= vertical * 28 * density
                return applyTarget(previous, snapshot.move(0, vertical))
            }
            moved = true
            val position = layout.move(dx, dy)
            val target = if (position != previous && position in snapshot.offset..snapshot.end) snapshot.jump(position) else previous
            if (target != previous) {
                remainderX = 0f
                remainderY = 0f
                return applyTarget(previous, target)
            }
            // Spatial hit testing can return the same offset when moving vertically
            // into a short line, trailing whitespace, or past visible bounds.
            if (vertical == 0) return false
            spatial = null
            remainderX = 0f
            remainderY = 0f
            return applyTarget(previous, snapshot.move(0, vertical))
        }
        remainderX -= horizontal * 12 * density
        remainderY -= vertical * 28 * density
        if (horizontal != 0 || vertical != 0) moved = true
        return applyTarget(previous, snapshot.move(horizontal, vertical))
    }

    fun selectMode(active: Boolean) {
        if (!this.active || connection() !== editor) return
        if (selecting == active) return
        selecting = active
        // A different finger owns the gesture now; do not inherit accumulated
        // motion from the previous one.
        remainderX = 0f
        remainderY = 0f
        if (active && selectionAnchor == null) selectionAnchor = buffer?.position
    }

    fun edge(horizontal: Int, vertical: Int): Boolean {
        val snapshot = buffer ?: return false
        if (connection() !== editor) {
            end()
            return false
        }
        // Relative grapheme steps allow edge scrolling past the originally visible spatial bounds.
        spatial = null
        moved = true
        remainderX = 0f
        remainderY = 0f
        val previous = snapshot.position
        return applyTarget(previous, snapshot.edge(horizontal, vertical))
    }

    private fun applyTarget(previous: Int, target: Int): Boolean {
        if (target == previous) return false
        val anchor =
            if (selecting) selectionAnchor ?: previous.also { selectionAnchor = it }
            else target.also { selectionAnchor = null }
        // Android accepts directional ranges: anchor first, moving endpoint second.
        // This keeps the active caret on the leading edge of a backwards selection.
        if (select(anchor, target)) return true
        end()
        return false
    }

    fun end() {
        generation++
        selecting = false
        selectionAnchor = null
        val previousEditor = editor
        val cancelMonitor = monitoring
        monitoring = false
        editor = null
        buffer = null
        spatial = null
        requested = false
        moved = false
        remainderX = 0f
        remainderY = 0f
        if (Build.VERSION.SDK_INT >= 34 && cancelMonitor && previousEditor != null && connection() === previousEditor) {
            try {
                previousEditor.requestCursorUpdates(0)
            } catch (_: RuntimeException) {
                // Local state must be released even if the old remote editor is gone.
                android.util.Log.w("RatsKeyTrackpad", "Unable to cancel old cursor updates")
            }
        }
    }

    @TargetApi(34)
    private class Spatial(
        val info: TextBoundsInfo,
        val inverse: Matrix,
        val area: RectF,
        var x: Float,
        var y: Float,
    ) {
        fun move(dx: Float, dy: Float): Int {
            x = (x + dx * .65f).coerceIn(area.left, area.right)
            y = (y + dy * .65f).coerceIn(area.top + 0.1f, area.bottom - 0.1f)
            val point = floatArrayOf(x, y)
            inverse.mapPoints(point)
            val position = info.getOffsetForPosition(point[0], point[1])
            // TextBoundsInfo describes characters, not the insertion slot after the final one.
            // Include that trailing boundary explicitly when the last grapheme is hit.
            if (
                position in info.startIndex until info.endIndex &&
                    info.graphemeSegmentFinder.nextEndBoundary(position) == info.endIndex
            ) {
                val last = RectF()
                info.getCharacterBounds(info.endIndex - 1, last)
                val rtl = info.getCharacterBidiLevel(info.endIndex - 1) % 2 != 0
                if (if (rtl) point[0] <= last.centerX() else point[0] >= last.centerX())
                    return info.endIndex
            }
            return position
        }
    }
}
