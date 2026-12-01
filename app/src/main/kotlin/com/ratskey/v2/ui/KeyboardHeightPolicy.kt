package com.ratskey.v2.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Pure sizing/gesture contract. Only the IME may persist an explicit user resize. */
internal object KeyboardHeightPolicy {
    const val AUTO_HEIGHT_DP = 0
    const val MIN_ROW_DP = 48

    /**
     * This deliberately claims a narrower cone than the existing directional shortcut recognizer.
     * Must be evaluated only for an unconsumed, single-contact Backspace gesture on final UP;
     * the existing long-press and horizontal delete shortcuts retain priority.
     */
    fun isResizeDrag(dx: Float, dy: Float, keyUnit: Float): Boolean {
        if (!dx.isFinite() || !dy.isFinite() || !keyUnit.isFinite() || keyUnit <= 0f) return false
        val upward = -dy
        return upward >= keyUnit * 1.25f && abs(dx) <= upward * .25f
    }

    /**
     * Explicit resizing may exceed the original automatic height, but leaves sufficient area
     * for the editor above it. reservedPx can account for the toolbar or other fixed IME chrome.
     */
    fun screenBudgetPx(screenHeightPx: Int, landscape: Boolean, reservedPx: Int = 0): Int =
        ((screenHeightPx.coerceAtLeast(1) * if (landscape) .68f else .62f).toInt() -
            reservedPx.coerceAtLeast(0)).coerceAtLeast(1)

    /**
     * Resolve a total keyboard-deck height preference into the integer per-row size used by
     * both display and recognition geometry. Auto is deliberately the caller's unchanged
     * baseline row height; custom sizes are bounded. Accessibility minimum is applied whenever
     * the screen budget can fit all rows, otherwise budget takes precedence.
     */
    fun rowHeightPx(
        requestedHeightDp: Int,
        density: Float,
        rows: Int,
        autoRowHeightPx: Int,
        screenBudgetPx: Int,
    ): Int {
        require(density.isFinite() && density > 0f)
        require(rows > 0)
        if (requestedHeightDp <= AUTO_HEIGHT_DP) return autoRowHeightPx.coerceAtLeast(1)
        val maximum = (screenBudgetPx / rows).coerceAtLeast(1)
        val minimum = ceil(MIN_ROW_DP * density).toInt().coerceIn(1, maximum)
        val requested = (requestedHeightDp.toDouble() * density / rows)
            .coerceIn(minimum.toDouble(), maximum.toDouble())
            .roundToInt()
        return requested.coerceIn(minimum, maximum)
    }

    /**
     * Convert an upward drag's displacement into a bounded total-height preference (dp).
     * Persist this only after the gesture recognizer has accepted isResizeDrag, and rebuild both
     * geometries only after all input callbacks are settled.
     */
    fun requestedFromDrag(
        currentHeightPx: Int,
        dy: Float,
        density: Float,
        rows: Int,
        screenBudgetPx: Int,
    ): Int {
        require(density.isFinite() && density > 0f)
        require(rows > 0)
        require(dy.isFinite())
        val maximum = (screenBudgetPx / rows).coerceAtLeast(1)
        val minimum = ceil(MIN_ROW_DP * density).toInt().coerceIn(1, maximum)
        val targetPx = (currentHeightPx.coerceAtLeast(1).toDouble() + (-dy).coerceAtLeast(0f))
            .coerceIn(minimum.toDouble() * rows, maximum.toDouble() * rows)
        return (targetPx / density).roundToInt().coerceAtLeast(1)
    }
}
