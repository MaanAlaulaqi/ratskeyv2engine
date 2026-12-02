package com.ratskey.v2.ui.settings.appearance.colors

import com.ratskey.v2.R
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ThemeFill

/** Explicit paint roles rather than deriving theme behaviour from translated labels. */
internal enum class ThemeColorRole(val labelRes: Int) {
    DECK(R.string.theme_keyboard_background),
    KEY(R.string.theme_letter_keys),
    FUNCTION(R.string.theme_function_keys),
    TEXT(R.string.theme_key_text),
    ACCENT(R.string.theme_accent),
    BORDER(R.string.theme_outline),
    PRESSED(R.string.theme_pressed_keys);

    fun color(theme: KeyboardTheme): Int = when (this) {
        DECK -> theme.deck
        KEY -> theme.key
        FUNCTION -> theme.function
        TEXT -> theme.text
        ACCENT -> theme.accent
        BORDER -> theme.border
        PRESSED -> theme.pressed
    }

    fun fill(theme: KeyboardTheme): ThemeFill? = when (this) {
        DECK -> theme.deckFill
        KEY -> theme.keyFill
        FUNCTION -> theme.functionFill
        else -> null
    }

    fun apply(theme: KeyboardTheme, color: Int, fill: ThemeFill?): KeyboardTheme = when (this) {
        DECK -> theme.copy(deck = color, deckFill = fill ?: theme.deckFill)
        KEY -> theme.copy(key = color, keyFill = fill ?: theme.keyFill)
        FUNCTION -> theme.copy(function = color, functionFill = fill ?: theme.functionFill)
        TEXT -> theme.copy(text = color)
        ACCENT -> theme.copy(accent = color)
        BORDER -> theme.copy(border = color)
        PRESSED -> theme.copy(pressed = color)
    }
}

/** Preserve translucent legacy roles when a user edits a different aspect of the fill. */
internal fun roleColorHex(color: Int): String =
    if (color ushr 24 == 255) String.format(java.util.Locale.ROOT, "#%06X", color and 0xffffff)
    else String.format(java.util.Locale.ROOT, "#%08X", color)

internal fun parseRoleHex(text: String, current: Int): Int? {
    val value = text.trim()
    if (!value.startsWith("#") || value.length !in setOf(7, 9)) return null
    val digits = value.substring(1)
    if (digits.any { it !in "0123456789abcdefABCDEF" }) return null
    val parsed = digits.toLongOrNull(16)?.toInt() ?: return null
    return if (value.length == 9) parsed else (parsed and 0x00ffffff) or (current and 0xff000000.toInt())
}
