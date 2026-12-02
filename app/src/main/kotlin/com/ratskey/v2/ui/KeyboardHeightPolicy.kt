package com.ratskey.v2.ui

import kotlin.math.abs
import kotlin.math.roundToInt

/** Discrete Backspace-up sizing: the accepted automatic deck plus three modest steps. */
internal object KeyboardHeightPolicy {
    const val SMALLEST = 0
    const val LARGEST = 3
    const val PORTRAIT_KEY = "keyboard_height_portrait_step"
    const val LANDSCAPE_KEY = "keyboard_height_landscape_step"
    const val LEGACY_DP_KEY = "keyboard_height_dp"
    private val scales = floatArrayOf(1f, 1.06f, 1.12f, 1.18f)

    fun preferenceKey(landscape: Boolean) = if (landscape) LANDSCAPE_KEY else PORTRAIT_KEY
    fun isPreference(key: String?) = key == PORTRAIT_KEY || key == LANDSCAPE_KEY
    fun normalize(level: Int) = level.takeIf { it in SMALLEST..LARGEST } ?: SMALLEST
    fun nextLevel(level: Int) = (normalize(level) + 1) % scales.size
    fun label(level: Int) = listOf("Smallest", "Small", "Medium", "Large")[normalize(level)]

    /** Single-contact, on release; does not overlap a horizontal word-delete gesture. */
    fun isResizeDrag(dx: Float, dy: Float, keyUnit: Float): Boolean {
        if (!dx.isFinite() || !dy.isFinite() || !keyUnit.isFinite() || keyUnit <= 0f) return false
        val upward = -dy
        return upward >= keyUnit * 1.25f && abs(dx) <= upward * .25f
    }

    /** Accepted baseline row size; both the live keyboard and read-only previews use this. */
    fun automaticRowHeightPx(density: Float, dpi: Float, screenHeightPx: Int, portrait: Boolean): Int {
        val minHeight = ((if (portrait) 1.45f else 1.14f) * dpi / 4).toInt()
        val maxHeight = (screenHeightPx * (if (portrait) 0.45f else 0.53f) / 4).toInt()
        return minOf(maxOf((55 * density).roundToInt(), minHeight), maxHeight.coerceAtLeast(1))
    }

    fun screenBudgetPx(screenHeightPx: Int, landscape: Boolean, reservedPx: Int = 0): Int =
        ((screenHeightPx.coerceAtLeast(1) * if (landscape) .68f else .62f).toInt() -
            reservedPx.coerceAtLeast(0)).coerceAtLeast(1)

    /** Never derive a size from distance or the currently enlarged height. All sizes use
     * the existing automatic row geometry, so repeated swipes cannot accumulate growth.
     * The smallest setting retains exactly the accepted baseline.
     */
    fun rowHeightPx(level: Int, rows: Int, autoRowHeightPx: Int, screenBudgetPx: Int): Int {
        require(rows > 0)
        val baseline = autoRowHeightPx.coerceAtLeast(1)
        val step = normalize(level)
        if (step == SMALLEST) return baseline
        val maxRow = (screenBudgetPx / rows).coerceAtLeast(baseline)
        return (baseline * scales[step]).roundToInt().coerceIn(baseline, maxRow)
    }
}
