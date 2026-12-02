package com.ratskey.v2.ui

import com.ratskey.v2.R

import android.content.Context
import android.graphics.*
import android.view.View
import com.ratskey.v2.data.FontRepository
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.SymbolDensity
import kotlin.math.roundToInt

/** Lightweight samples for auxiliary surfaces; no dictionaries, editor text or picker queries. */
internal class ThemeSampleView(context: Context, theme: KeyboardTheme) : View(context) {
    private val fonts = FontRepository(context)
    private val prefs = context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val board = RectF()
    private val rect = RectF()
    private val density = resources.displayMetrics.density
    private val emoji = listOf("😀", "😎", "👍", "🎉", "⭐", "♥", "🐱", "🌙", "🦝", "🌿", "🪻", "🎈", "🧡", "✨", "🍉", "🐾")
    private val words = listOf("hello", "world", "café", "سلام", "q", "w", "e", "r")
    private val punctuation = listOf(",", "'", "?", "\"", "!", ".", "⌫", "↵")
    private val headers = listOf(context.getString(R.string.preview_emoji_unicode), context.getString(R.string.preview_search_symbols), context.getString(R.string.preview_punctuation))
    private val keyFaces = mutableMapOf<String, Typeface>()
    private val barFaces = mutableMapOf<String, Typeface>()
    private var typography = KeyboardTypography.read(prefs, theme.appearance.typography)
    var theme: KeyboardTheme = theme
        set(value) {
            if (field == value) return
            field = value
            prepareFonts()
            invalidate()
        }
    var mode = 1
        set(value) { field = value; invalidate() }

    init {
        contentDescription = context.getString(R.string.preview_sample_keyboard_appearance)
        prepareFonts()
    }

    private fun prepareFonts() {
        typography = KeyboardTypography.read(prefs, theme.appearance.typography)
        keyFaces.clear()
        barFaces.clear()
        (emoji + words + punctuation).forEach {
            keyFaces[it] = fonts.resolveForText(theme.appearance.keyFont, it)
            barFaces[it] = fonts.resolveForText(theme.appearance.candidateFont, it)
        }
        headers.forEach { barFaces[it] = fonts.resolveForText(theme.appearance.candidateFont, it) }
    }

    override fun onDraw(canvas: Canvas) {
        board.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawColor(theme.deck)
        p.shader = theme.deckFill.shader(board)
        p.color = Color.WHITE
        if (p.shader != null) canvas.drawRect(board, p)
        p.shader = null

        val comfortable = when (theme.appearance.density) {
            SymbolDensity.COMPACT -> false
            SymbolDensity.COMFORTABLE -> true
            null -> prefs.getString("picker_density", "compact") == "comfortable"
        }
        val columns = when (mode) {
            1 -> NativeUiTokens.pickerGrid(
                (width / density).roundToInt(),
                emotes = false,
                density = if (comfortable) PickerDensity.COMFORTABLE else PickerDensity.COMPACT,
                fontScale = resources.configuration.fontScale,
            ).columns
            else -> 4
        }
        val labels = when (mode) {
            1 -> emoji
            2 -> words
            else -> punctuation
        }
        rect.set(3f * density, 3f * density, width - 3f * density, height * .28f)
        cell(canvas, rect, headers[(mode - 1).coerceIn(0, 2)], true, false, true, header = true)
        val cw = width / columns.toFloat()
        val ch = height * .34f
        val gap = minOf(theme.appearance.keys.gapDp * density, cw * .2f, ch * .2f)
        for (i in 0 until minOf(labels.size, columns * 2)) {
            val x = (i % columns) * cw
            val y = height * .3f + (i / columns) * ch
            rect.set(x + gap, y + gap, x + cw - gap, y + ch - gap)
            cell(canvas, rect, labels[i], mode == 3, i == 2, mode == 2 && i < 4)
        }
    }

    private fun cell(canvas: Canvas, rect: RectF, label: String, special: Boolean, pressed: Boolean, toolbar: Boolean, header: Boolean = false) {
        val fill = if (special) theme.functionFill else theme.keyFill
        val radius = minOf(theme.appearance.keys.radiusDp * density, rect.width() / 2, rect.height() / 2)
        p.color = if (pressed) theme.pressed else if (special) theme.function else theme.key
        p.shader = if (pressed) null else fill.shader(if (fill.continuous) board else rect)
        p.style = Paint.Style.FILL
        canvas.drawRoundRect(rect, radius, radius, p)
        p.shader = null
        if (theme.appearance.keys.borderDp > 0f) {
            p.style = Paint.Style.STROKE
            p.color = theme.border
            p.strokeWidth = theme.appearance.keys.borderDp * density
            canvas.drawRoundRect(rect, radius, radius, p)
        }
        p.style = Paint.Style.FILL
        p.color = theme.text
        p.textAlign = Paint.Align.CENTER
        p.typeface = (if (toolbar) barFaces[label] else keyFaces[label]) ?: Typeface.DEFAULT
        val desired = when {
            header -> typography.toolbarSp
            toolbar -> typography.candidateSp
            else -> typography.keySp
        }
        p.textSize = minOf(desired * resources.displayMetrics.scaledDensity, rect.height() * .65f)
        val measured = p.measureText(label)
        if (measured > rect.width() * .9f && measured > 0) p.textSize *= rect.width() * .9f / measured
        val glow = theme.appearance.textGlow
        val enabled = glow.active(if (toolbar) glow.candidates else mode == 3 && glow.keys)
        if (enabled) p.setShadowLayer(glow.radiusDp * density, 0f, 0f, glow.shadowColor())
        canvas.drawText(label, rect.centerX(), rect.centerY() - (p.ascent() + p.descent()) / 2, p)
        if (enabled) p.clearShadowLayer()
    }
}
