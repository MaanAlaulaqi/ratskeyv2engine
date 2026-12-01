package com.ratskey.v2.ui

import android.graphics.*
import com.ratskey.v2.data.FillMode
import com.ratskey.v2.data.ThemeFill
import kotlin.math.*

/** Called during layout/theme changes, not for each touch event. */
internal fun ThemeFill.shader(rect: RectF): Shader? {
    if (mode == FillMode.SOLID || rect.width() <= 0 || rect.height() <= 0) return null
    val stops = positions.map { it / 100f }.toFloatArray()
    val values = colors.toIntArray()
    return when (mode) {
        FillMode.SOLID -> null
        FillMode.LINEAR -> {
            val radians = Math.toRadians(angle.toDouble())
            val dx = cos(radians).toFloat()
            val dy = sin(radians).toFloat()
            val extent = (abs(dx) * rect.width() + abs(dy) * rect.height()) / 2f
            LinearGradient(
                rect.centerX() - dx * extent,
                rect.centerY() - dy * extent,
                rect.centerX() + dx * extent,
                rect.centerY() + dy * extent,
                values,
                stops,
                Shader.TileMode.CLAMP,
            )
        }
        FillMode.RADIAL ->
            RadialGradient(
                rect.left + rect.width() * centerX / 100f,
                rect.top + rect.height() * centerY / 100f,
                max(rect.width(), rect.height()) * radius / 100f,
                values,
                stops,
                Shader.TileMode.CLAMP,
            )
    }
}

/** Shared themed surface for native controls and auxiliary panels. */
internal class ThemeSurface(
    private val base: Int,
    private val fill: ThemeFill,
    private val radius: Float = 0f,
    private val outline: Int? = null,
    private val stroke: Float = 1f,
) : android.graphics.drawable.Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var shader: Shader? = null

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        shader = fill.shader(rect)
    }

    override fun draw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = base
        canvas.drawRoundRect(rect, radius, radius, paint)
        shader?.let {
            paint.shader = it
            paint.color = Color.WHITE
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
        }
        outline?.let {
            paint.color = it
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Legacy Drawable API") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
