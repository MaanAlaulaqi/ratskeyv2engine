package com.ratskey.v2.ui.settings.designsystem

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Tiny monochrome glyphs for settings navigation. Physical IME symbols are unrelated. */
internal enum class SettingsIcon { BACK, GLOBE, TYPING, FIELD, PALETTE, FEEDBACK, SYSTEM, CHEVRON, CHECK, CLOSE, ABOUT, SUN, MOON }

internal class SettingsGlyph(private val kind: SettingsIcon, private val tint: Int, private val size: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint; style = Paint.Style.STROKE; strokeWidth = 1.7f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Android drawable API")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width()/24f, bounds.height()/24f)
        if (layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL &&
            kind in listOf(SettingsIcon.BACK, SettingsIcon.CHEVRON)) {
            canvas.translate(24f, 0f)
            canvas.scale(-1f, 1f)
        }
        fun line(vararg values: Float) {
            val path = Path().apply {
                moveTo(values[0], values[1])
                for (i in 2 until values.size step 2) lineTo(values[i], values[i+1])
            }
            canvas.drawPath(path, paint)
        }
        fun circle(x: Float, y: Float, radius: Float) = canvas.drawCircle(x, y, radius, paint)
        fun rect(l: Float,t:Float,r:Float,b:Float) = canvas.drawRoundRect(RectF(l,t,r,b),2f,2f,paint)
        when (kind) {
            SettingsIcon.BACK -> { line(10f,5f,3f,12f,10f,19f); line(3f,12f,21f,12f) }
            SettingsIcon.CHEVRON -> line(9f,5f,16f,12f,9f,19f)
            SettingsIcon.CHECK -> line(4f,12f,10f,18f,20f,6f)
            SettingsIcon.CLOSE -> { line(5f,5f,19f,19f); line(19f,5f,5f,19f) }
            SettingsIcon.GLOBE -> {
                circle(12f,12f,9f); canvas.drawOval(RectF(8f,3f,16f,21f),paint)
                line(3f,12f,21f,12f)
            }
            SettingsIcon.TYPING -> {
                rect(3f,5f,21f,18f)
                for (y in listOf(9f,12f)) for (x in listOf(6f,10f,14f,18f)) circle(x,y,.2f)
                line(8f,15f,16f,15f)
            }
            SettingsIcon.FIELD -> {
                rect(3f,4f,21f,20f)
                line(7f,9f,17f,9f); line(7f,13f,14f,13f); line(7f,16f,11f,16f)
            }
            SettingsIcon.PALETTE -> {
                circle(12f,12f,9f); circle(8f,8f,1f); circle(15f,7f,1f)
                circle(17f,12f,1f); circle(7f,15f,1f); line(12f,17f,15f,17f)
            }
            SettingsIcon.FEEDBACK -> {
                rect(8f,3f,16f,21f); line(4f,7f,2f,10f,4f,14f,2f,17f)
                line(20f,7f,22f,10f,20f,14f,22f,17f); line(11f,18f,13f,18f)
            }
            SettingsIcon.ABOUT -> {
                circle(12f,12f,9f); circle(12f,7.5f,.4f); line(12f,11f,12f,17f)
            }
            SettingsIcon.SUN -> {
                circle(12f,12f,4.5f)
                line(12f,2f,12f,4f); line(12f,20f,12f,22f)
                line(2f,12f,4f,12f); line(20f,12f,22f,12f)
                line(5f,5f,6.5f,6.5f); line(17.5f,17.5f,19f,19f)
                line(5f,19f,6.5f,17.5f); line(17.5f,6.5f,19f,5f)
            }
            SettingsIcon.MOON -> canvas.drawPath(Path().apply {
                moveTo(20.5f,15f)
                cubicTo(18f,23f,5f,23f,3.5f,13f)
                cubicTo(2.6f,7f,7f,3f,12f,3.2f)
                cubicTo(7f,10f,13f,18f,20.5f,15f)
                close()
            }, paint)
            SettingsIcon.SYSTEM -> {
                circle(12f,12f,4f); circle(12f,12f,8f)
                line(12f,1f,12f,4f); line(12f,20f,12f,23f); line(1f,12f,4f,12f); line(20f,12f,23f,12f)
            }
        }
        canvas.restore()
    }
}
