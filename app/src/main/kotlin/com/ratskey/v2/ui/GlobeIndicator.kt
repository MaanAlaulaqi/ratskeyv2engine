package com.ratskey.v2.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/**
 * Monochrome rendering of U+1F310 GLOBE WITH MERIDIANS in text presentation.
 * Android font fallback may ignore VS15 and draw a color emoji, so draw its
 * familiar meridian/equator form with the active theme's text color.
 */
internal class GlobeIndicator {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val meridian = RectF()

    fun draw(canvas: Canvas, rect: RectF, color: Int, diameter: Float, density: Float) {
        val size = minOf(diameter, rect.width() * .55f, rect.height() * .52f)
        if (size <= 0) return
        val x = rect.centerX()
        val y = rect.centerY()
        val radius = size / 2
        paint.color = color
        paint.strokeWidth = maxOf(1.2f * density, size * .065f)
        canvas.drawCircle(x, y, radius, paint)
        meridian.set(x - radius * .44f, y - radius, x + radius * .44f, y + radius)
        canvas.drawOval(meridian, paint)
        canvas.drawLine(x - radius, y, x + radius, y, paint)
        val halfWidth = radius * .835f
        val latitude = radius * .55f
        canvas.drawLine(x - halfWidth, y - latitude, x + halfWidth, y - latitude, paint)
        canvas.drawLine(x - halfWidth, y + latitude, x + halfWidth, y + latitude, paint)
    }
}
