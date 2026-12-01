package com.ratskey.v2.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import com.ratskey.v2.data.TrailSettings
import com.ratskey.v2.data.TrailStyle

/** Visual-only renderer. Reuses all Android drawing state; samples at most 64 positions
 * across at most eight contours, independently of the recognizer's recorded samples. */
internal class GestureTrailRenderer(private val density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val measure = PathMeasure()
    private val position = FloatArray(2)
    private data class GlyphLayout(val text: String, val size: Float, val baseline: Float)
    private val glyphCache = LinkedHashMap<TrailSettings, List<GlyphLayout>>(8, .75f, true)
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT }

    /** Precompute typography on profile changes, rather than in pointer sampling or each frame. */
    fun prepare(settings: TrailSettings) {
        if (settings.style !in setOf(TrailStyle.CHARACTERS, TrailStyle.EMOJI, TrailStyle.SPARKLES)) return
        glyphs(settings)
    }

    private fun glyphs(settings: TrailSettings): List<GlyphLayout> {
        glyphCache[settings]?.let { return it }
        val sequence = when (settings.style) {
            TrailStyle.SPARKLES -> listOf("✦")
            TrailStyle.EMOJI -> TrailRenderPolicy.glyphSequence(
                if (settings.glyph == TrailSettings.DEFAULT_GLYPH) "✨" else settings.glyph)
            TrailStyle.CHARACTERS -> TrailRenderPolicy.glyphSequence(settings.glyph)
            else -> emptyList()
        }
        val layouts = sequence.map { glyph ->
            val size = settings.particleSizeDp * density
            glyphPaint.textSize = size
            val measured = glyphPaint.measureText(glyph)
            if (measured > 1.5f * size) glyphPaint.textSize *= (1.5f * size / measured)
            GlyphLayout(glyph, glyphPaint.textSize, -(glyphPaint.ascent() + glyphPaint.descent()) / 2f)
        }
        if (glyphCache.size >= 8) glyphCache.remove(glyphCache.keys.first())
        glyphCache[settings] = layouts
        return layouts
    }

    private val rainbow = intArrayOf(0xffff5263.toInt(), 0xffffa552.toInt(), 0xffffe56b.toInt(),
        0xff63e6a0.toInt(), 0xff51c9ff.toInt(), 0xffc18cff.toInt())

    fun draw(canvas: Canvas, path: Path, settings: TrailSettings, fade: Float = 1f) {
        if (settings.style == TrailStyle.OFF) return
        val alpha = TrailRenderPolicy.alpha(Color.alpha(settings.color), settings.opacity, fade)
        if (alpha == 0) return
        val width = settings.thicknessDp * density
        val radius = settings.particleSizeDp * density / 2f
        val glow = settings.glow / 100f
        paint.color = settings.color
        paint.alpha = alpha
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        if (settings.style == TrailStyle.CLASSIC || settings.style == TrailStyle.NEON) {
            if (glow > 0f) {
                paint.strokeWidth = width + 8f * density * glow
                paint.alpha = (alpha * .18f * glow).toInt()
                canvas.drawPath(path, paint)
                paint.strokeWidth = width + 3f * density * glow
                paint.alpha = (alpha * .35f * glow).toInt()
                canvas.drawPath(path, paint)
            }
            paint.strokeWidth = width
            paint.alpha = alpha
            canvas.drawPath(path, paint)
            return
        }

        val glyphs = if (settings.style == TrailStyle.CHARACTERS ||
            settings.style == TrailStyle.EMOJI || settings.style == TrailStyle.SPARKLES)
            glyphs(settings) else emptyList()
        measure.setPath(path, false)
        var budget = TrailRenderPolicy.MAX_PARTICLES
        var contour = 0
        var particle = 0
        do {
            val length = measure.length
            val count = TrailRenderPolicy.sampleCount(length, settings.spacingDp * density, budget)
            var prevX = 0f
            var prevY = 0f
            var hasPrevious = false
            for (i in 0 until count) {
                val fraction = if (count <= 1) 1f else i.toFloat() / (count - 1)
                if (!measure.getPosTan(length * fraction, position, null)) continue
                val x = position[0]
                val y = position[1]
                val color = if (settings.style == TrailStyle.RAINBOW)
                    rainbow[particle % rainbow.size] else settings.color
                paint.color = color
                paint.alpha = alpha
                paint.style = Paint.Style.FILL
                val size = when (settings.style) {
                    TrailStyle.COMET -> radius * (.22f + .78f * fraction)
                    else -> radius
                }
                if (glow > 0f) {
                    paint.alpha = (alpha * .15f * glow).toInt()
                    canvas.drawCircle(x, y, size + 4f * density * glow, paint)
                    paint.alpha = alpha
                }
                when (settings.style) {
                    TrailStyle.CHARACTERS, TrailStyle.EMOJI, TrailStyle.SPARKLES -> {
                        val glyph = glyphs[particle % glyphs.size]
                        paint.textSize = glyph.size
                        canvas.drawText(glyph.text, x, y + glyph.baseline, paint)
                    }
                    TrailStyle.RAINBOW -> {
                        if (hasPrevious) {
                            paint.strokeWidth = width
                            canvas.drawLine(prevX, prevY, x, y, paint)
                        } else canvas.drawCircle(x, y, width / 2f, paint)
                    }
                    TrailStyle.COMET -> {
                        paint.alpha = (alpha * (.3f + .7f * fraction)).toInt()
                        canvas.drawCircle(x, y, size, paint)
                    }
                    else -> canvas.drawCircle(x, y, size, paint)
                }
                prevX = x
                prevY = y
                hasPrevious = true
                particle++
            }
            budget -= count
            contour++
        } while (budget > 0 && contour < TrailRenderPolicy.MAX_CONTOURS && measure.nextContour())
        // Do not retain a pointer path across draws or expose its contents elsewhere.
        measure.setPath(null, false)
    }
}
