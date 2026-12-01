package com.ratskey.v2.ui

import android.content.Context
import android.graphics.*
import android.view.View
import com.ratskey.v2.data.KeyboardTheme

/** Lightweight samples for the auxiliary keyboard surfaces; no dictionaries or picker queries. */
internal class ThemeSampleView(context: Context, var theme: KeyboardTheme) : View(context) {
    var mode = 1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val board = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawColor(theme.deck)
        p.shader = theme.deckFill.shader(board)
        p.color = Color.WHITE
        if (p.shader != null) canvas.drawRect(board, p)
        p.shader = null
        fun cell(rect: RectF, label: String, special: Boolean = false, pressed: Boolean = false) {
            val fill = if (special) theme.functionFill else theme.keyFill
            p.color = if (pressed) theme.pressed else if (special) theme.function else theme.key
            p.shader = if (pressed) null else fill.shader(if (fill.continuous) board else rect)
            p.style = Paint.Style.FILL
            canvas.drawRoundRect(rect, 12f, 12f, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.color = theme.border
            p.strokeWidth = 2f
            canvas.drawRoundRect(rect, 12f, 12f, p)
            p.style = Paint.Style.FILL
            p.color = theme.text
            p.textAlign = Paint.Align.CENTER
            p.textSize = minOf(rect.height() * .46f, rect.width() * .55f)
            canvas.drawText(
                label,
                rect.centerX(),
                rect.centerY() - (p.ascent() + p.descent()) / 2,
                p,
            )
        }
        val labels =
            when (mode) {
                1 -> listOf("😀", "😎", "👍", "🎉", "⭐", "♥", "🐱", "🌙")
                2 -> listOf("q", "w", "e", "r", "a", "s", "d", "f")
                else -> listOf(",", "'", "?", "\"", "!", ".", "⌫", "↵")
            }
        cell(
            RectF(6f, 6f, width - 6f, height * .28f),
            when (mode) {
                1 -> "Emoji  •  Unicode"
                2 -> "Search symbols"
                else -> "Punctuation"
            },
            true,
        )
        val cw = width / 4f
        val ch = height * .34f
        labels.forEachIndexed { i, label ->
            val x = (i % 4) * cw
            val y = height * .3f + (i / 4) * ch
            cell(RectF(x + 4, y + 4, x + cw - 4, y + ch - 4), label, mode == 3, i == 2)
        }
    }
}
