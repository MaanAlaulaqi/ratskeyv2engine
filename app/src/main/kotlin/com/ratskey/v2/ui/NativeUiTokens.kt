package com.ratskey.v2.ui

import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ThemeFill
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

enum class PickerDensity {
    COMPACT,
    COMFORTABLE,
}

/** Picker-only dimensions. They must never be used to lay out gesture keys. */
data class PickerGridMetrics(
    val columns: Int,
    val cellHeightDp: Int,
    val minimumColumnDp: Int,
    val gapDp: Int,
    val glyphSp: Int,
)

/**
 * Semantic presentation-only tokens shared by Canvas and native widgets.
 *
 * Resolve once per theme/typography change, outside draw and pointer hot paths.
 * Theme fills and explicitly configured colors are preserved. Contrast-derived colors are
 * reserved for ancillary labels/highlights, never the user's configured primary key text.
 */
data class NativeUiTokens(
    val background: Int,
    val backgroundFill: ThemeFill,
    val contentSurface: Int,
    val contentFill: ThemeFill,
    val controlSurface: Int,
    val controlFill: ThemeFill,
    val primaryText: Int,
    val mutedText: Int,
    val highlightText: Int,
    val selectedSurface: Int,
    val selectedText: Int,
    val pressedSurface: Int,
    val border: Int,
    val typography: KeyboardTypography,
) {
    companion object {
        const val toolbarHeightDp = 48
        const val menuWidthDp = 48
        const val controlCornerDp = 6
        const val keyVisualCornerDp = 5
        const val panelPaddingDp = 6
        const val horizontalLabelPaddingDp = 8
        const val iconDp = 20
        const val borderDp = 1

        private val black = 0xff000000.toInt()
        private val white = 0xffffffff.toInt()

        /**
         * Original near-black preset. Adding it to the profile list should be opt-in:
         * do not replace existing named presets, silently select it or overwrite custom profiles.
         */
        fun nearBlackTheme() = KeyboardTheme(
            name = "Carbon",
            deck = 0xff0c0c0e.toInt(),
            key = 0xff18181b.toInt(),
            function = 0xff252529.toInt(),
            text = 0xfff5f5f6.toInt(),
            accent = 0xffbcbcc3.toInt(),
            border = 0xff35353b.toInt(),
            gradientEnd = 0xff18181b.toInt(),
            gradient = "Solid",
            pressed = 0xff48484f.toInt(),
        )

        fun from(
            theme: KeyboardTheme,
            typography: KeyboardTypography = KeyboardTypography(),
        ): NativeUiTokens {
            val deck = composite(theme.deck, black)
            val muted = mix(composite(theme.text, deck), deck, 0.70)
            val selected = theme.accent
            return NativeUiTokens(
                background = theme.deck,
                backgroundFill = theme.deckFill,
                contentSurface = theme.key,
                contentFill = theme.keyFill,
                controlSurface = theme.function,
                controlFill = theme.functionFill,
                primaryText = theme.text,
                mutedText = readable(muted, theme.text, deck),
                highlightText = readable(theme.accent, theme.text, deck),
                selectedSurface = selected,
                selectedText = readable(theme.text, theme.deck, composite(selected, deck)),
                pressedSurface = theme.pressed,
                border = theme.border,
                typography = typography,
            )
        }

        /**
         * Compute columns from the actual available panel width in dp. Space budgets affect
         * only symbol browsing; the keyboard geometry and toolbar height remain independent.
         * Compact is an explicit density choice with a 44dp target, while comfortable and
         * enlarged system fonts use at least 48dp. Font enlargement expands cells rather
         * than reducing text size. The Android view is still responsible for applying sp.
         */
        fun pickerGrid(
            widthDp: Int,
            emotes: Boolean,
            density: PickerDensity = PickerDensity.COMPACT,
            fontScale: Float = 1f,
        ): PickerGridMetrics {
            val scale = fontScale.takeIf { it.isFinite() && it >= 1f } ?: 1f
            val compact = density == PickerDensity.COMPACT && scale <= 1f
            val gap = if (compact) 2 else 4
            val target = if (compact) 44 else 48
            val minimumWidth = if (emotes) {
                ceil((if (compact) 100 else 112) * scale).toInt()
            } else {
                ceil(target * scale).toInt()
            }
            val cellHeight = if (emotes) ceil(48 * scale).toInt() else minimumWidth
            val available = (widthDp - 2 * panelPaddingDp).coerceAtLeast(0)
            val columns = ((available + gap).toLong() / (minimumWidth.toLong() + gap))
                .toInt().coerceIn(1, if (emotes) 4 else 10)
            return PickerGridMetrics(
                columns = columns,
                cellHeightDp = cellHeight,
                minimumColumnDp = minimumWidth,
                gapDp = gap,
                glyphSp = if (emotes) 18 else if (compact) 28 else 30,
            )
        }

        /**
         * WCAG contrast of a foreground painted over a solid background. Translucent backgrounds
         * use black as the backing canvas; custom multistop fills need separate visual review.
         */
        internal fun contrastRatio(foreground: Int, background: Int): Double {
            val bg = composite(background, black)
            val fg = composite(foreground, bg)
            val a = luminance(fg)
            val b = luminance(bg)
            return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
        }

        private fun readable(preferred: Int, fallback: Int, bg: Int): Int =
            when {
                contrastRatio(preferred, bg) >= 4.5 -> preferred
                contrastRatio(fallback, bg) >= 4.5 -> fallback
                contrastRatio(white, bg) >= contrastRatio(black, bg) -> white
                else -> black
            }

        private fun luminance(color: Int): Double {
            fun linear(channel: Int): Double {
                val v = channel / 255.0
                return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
            }
            return .2126 * linear(color ushr 16 and 0xff) +
                .7152 * linear(color ushr 8 and 0xff) +
                .0722 * linear(color and 0xff)
        }

        private fun mix(foreground: Int, background: Int, weight: Double): Int {
            fun channel(shift: Int): Int =
                (((foreground ushr shift and 0xff) * weight) +
                    (background ushr shift and 0xff) * (1 - weight)).roundToInt()
            return black or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }

        private fun composite(foreground: Int, opaqueBackground: Int): Int =
            mix(foreground, opaqueBackground, (foreground ushr 24 and 0xff) / 255.0)
    }
}
