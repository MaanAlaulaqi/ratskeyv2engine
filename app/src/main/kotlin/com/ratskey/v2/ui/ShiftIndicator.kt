package com.ratskey.v2.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.ratskey.v2.ime.ShiftMode

/** Vector arrow avoids relying on platform fonts to distinguish outline and filled states. */
internal class ShiftIndicator {
    private val arrow = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, rect: RectF, mode: ShiftMode, themeText: Int, density: Float) {
        val size = minOf(rect.width() * .50f, rect.height() * .44f, 28f * density)
        if (size <= 0) return
        val x = rect.centerX()
        val y = rect.centerY()
        arrow.rewind()
        arrow.moveTo(x, y - size * .54f)
        arrow.lineTo(x + size * .52f, y - size * .05f)
        arrow.lineTo(x + size * .23f, y - size * .05f)
        arrow.lineTo(x + size * .23f, y + size * .50f)
        arrow.lineTo(x - size * .23f, y + size * .50f)
        arrow.lineTo(x - size * .23f, y - size * .05f)
        arrow.lineTo(x - size * .52f, y - size * .05f)
        arrow.close()
        paint.color = if (mode == ShiftMode.LOCKED) Color.rgb(24, 29, 36) else themeText
        paint.style = if (mode == ShiftMode.OFF) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = 1.6f * density
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(arrow, paint)
    }

    companion object {
        // Blend with the actual theme's base or gradient instead of replacing it.
        const val LOCKED_OVERLAY = 0xA6FFFFFF.toInt()
    }
}
