package com.ratskey.v2.ui

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Pure decorative limits and timing; recognition never consumes these values. */
internal object TrailRenderPolicy {
    const val MAX_PARTICLES = 64
    const val MAX_CONTOURS = 8
    const val MAX_COMPLETED = 12
    // Far above a normal swipe; an indefinitely held contact still cannot grow a visual path.
    const val MAX_POINTS = 1024

    fun trimmed(pointCount: Int) = pointCount >= MAX_POINTS

    fun appendCount(pointCount: Int, discontinuity: Boolean): Int =
        if (trimmed(pointCount)) if (discontinuity) 1 else 2
        else pointCount.coerceAtLeast(1) + 1
    const val MAX_GLYPHS = 8

    /** A pipe-separated sequence preserves complete grapheme/ZWJ stamps verbatim. */
    fun glyphSequence(value: String): List<String> =
        value.split('|').map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_GLYPHS)
            .ifEmpty { listOf("✦") }

    fun alpha(colorAlpha: Int, opacity: Int, fade: Float): Int =
        (colorAlpha.coerceIn(0, 255) * (opacity.coerceIn(0, 100) / 100f) *
            fade.coerceIn(0f, 1f)).roundToInt()

    fun fade(elapsedMs: Long, fadeMs: Int, reducedMotion: Boolean): Float {
        if (fadeMs <= 0) return 1f
        if (elapsedMs >= fadeMs) return 0f
        if (reducedMotion) return 1f
        return (1f - elapsedMs.coerceAtLeast(0L).toFloat() / fadeMs).coerceIn(0f, 1f)
    }

    /** Endpoint-inclusive sampling with a fixed budget regardless of path length. */
    fun sampleCount(length: Float, spacing: Float, budget: Int = MAX_PARTICLES): Int {
        if (!length.isFinite() || !spacing.isFinite() || length <= 0f || spacing <= 0f || budget <= 0)
            return 0
        return (ceil(length / spacing).toInt().coerceIn(1, MAX_PARTICLES) + 1)
            .coerceAtMost(budget.coerceAtMost(MAX_PARTICLES))
    }
}
