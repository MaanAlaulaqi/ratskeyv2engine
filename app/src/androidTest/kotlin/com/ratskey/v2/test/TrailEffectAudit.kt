package com.ratskey.v2.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.ratskey.v2.data.AppearanceProfile
import com.ratskey.v2.data.TrailStyle
import com.ratskey.v2.ui.GestureTrailRenderer

/** Real Canvas rendering assertions independent of touch/recognition. */
internal object TrailEffectAudit {
    fun run() {
        val renderer = GestureTrailRenderer(1f)
        val defaults = AppearanceProfile()
        val path = Path().apply { moveTo(12f, 40f); lineTo(96f, 40f) }
        val bitmap = Bitmap.createBitmap(128, 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pixels = IntArray(128 * 80)
        fun paintCount(): Int {
            bitmap.getPixels(pixels, 0, 128, 0, 0, 128, 80)
            return pixels.count { Color.alpha(it) != 0 }
        }
        try {
            val first = defaults.firstTrail
            renderer.draw(canvas, path, first)
            bitmap.getPixels(pixels, 0, 128, 0, 0, 128, 80)
            val expected = pixels.clone()
            bitmap.eraseColor(Color.TRANSPARENT)
            val legacy = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = 0xff41d3e2.toInt()
            }
            canvas.drawPath(path, legacy)
            bitmap.getPixels(pixels, 0, 128, 0, 0, 128, 80)
            check(expected.contentEquals(pixels)) { "Default Classic differs from RC2" }
            val plainCount = paintCount()
            bitmap.eraseColor(Color.TRANSPARENT)
            renderer.draw(canvas, path, first.copy(style = TrailStyle.NEON, glow = 75))
            check(paintCount() > plainCount)
            for (style in TrailStyle.entries) {
                bitmap.eraseColor(Color.TRANSPARENT)
                renderer.draw(canvas, path, first.copy(style = style))
                check((paintCount() > 0) == (style != TrailStyle.OFF)) { "Trail style $style" }
            }
            bitmap.eraseColor(Color.TRANSPARENT)
            renderer.draw(canvas, path, defaults.secondTrail)
            check(Color.red(bitmap.getPixel(54, 40)) > Color.red(first.color))
            bitmap.eraseColor(Color.TRANSPARENT)
            renderer.draw(canvas, path, first, 0f)
            check(paintCount() == 0)
        } finally { bitmap.recycle() }
    }
}
