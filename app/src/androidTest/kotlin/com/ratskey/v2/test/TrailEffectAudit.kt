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
    /** Warmed, bounded two-trail software Canvas workload on the dedicated emulator.
     * ART counters are process-wide, not exact per-frame allocations or phone GPU timings.
     */
    fun profile(): String {
        val bitmap = Bitmap.createBitmap(1080, 420, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val renderer = GestureTrailRenderer(3f)
        val paths = List(2) { finger ->
            Path().apply {
                moveTo(10f, 40f + finger * 170)
                repeat(1023) { i ->
                    lineTo(10f + (i % 50) * 21f, 40f + finger * 170 + (i % 11) * 12f)
                }
            }
        }
        val base = AppearanceProfile()
        fun allocated() = android.os.Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()
        fun run(label: String, first: com.ratskey.v2.data.TrailSettings, second: com.ratskey.v2.data.TrailSettings): String {
            fun frame() {
                bitmap.eraseColor(Color.TRANSPARENT)
                renderer.draw(canvas, paths[0], first)
                renderer.draw(canvas, paths[1], second)
            }
            repeat(15) { frame() }
            val before = allocated()
            val samples = LongArray(60) {
                val start = System.nanoTime()
                frame()
                System.nanoTime() - start
            }.sortedArray()
            val after = allocated()
            val bytes = if (before != null && after != null && after >= before) (after - before).toString() else "unavailable"
            return "$label: p50=${samples[30] / 1_000_000.0} ms, p95=${samples[56] / 1_000_000.0} ms, max=${samples.last() / 1_000_000.0} ms, ART process allocated bytes=$bytes (60 frames)"
        }
        return try {
            listOf(
                "PROFILE software Canvas 1080x420 / two 1024-point paths, warmed, emulator only",
                run("Classic", base.firstTrail, base.secondTrail),
                run("Neon + Emoji with glow", base.firstTrail.copy(style = TrailStyle.NEON, glow = 100, thicknessDp = 12f),
                    base.secondTrail.copy(style = TrailStyle.EMOJI, glow = 100, particleSizeDp = 32f, spacingDp = 6f, glyph = "✨|🦝|🐾")),
            ).joinToString("\n")
        } finally { bitmap.recycle() }
    }
}
