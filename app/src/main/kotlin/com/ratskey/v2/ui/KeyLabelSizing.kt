package com.ratskey.v2.ui

/** Fit actual glyph extents into existing key bounds, preserving the requested size when possible. */
internal object KeyLabelSizing {
    fun fit(
        requested: Float,
        measuredWidth: Float,
        inkHeight: Float,
        availableWidth: Float,
        availableHeight: Float,
    ): Float {
        val widthScale = if (measuredWidth > 0f) availableWidth / measuredWidth else 1f
        val heightScale = if (inkHeight > 0f) availableHeight / inkHeight else 1f
        return requested * minOf(1f, widthScale, heightScale).coerceAtLeast(0f)
    }
}
