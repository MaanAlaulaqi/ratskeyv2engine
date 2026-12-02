package com.ratskey.v2.ui

import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ThemeFill
import kotlin.math.ceil
import com.ratskey.v2.ui.shared.ColorContrast

enum class PickerDensity {
    COMPACT,
    COMFORTABLE,
}

/** Popup roles resolve their own metrics, even while their visual defaults coincide. */
internal data class PopupChipMetrics(
    val textSizeSp: Float,
    val minimumWidthDp: Int,
    val horizontalPaddingDp: Int,
    val endMarginDp: Int,
    val cornerRadiusDp: Int,
)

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
        // Keep picker controls and IME toolbar visuals independent. The keyboard budget
        // is an explicit geometry constraint, not a side effect of a picker style change.
        const val imeToolbarHeightDp = 48
        const val pickerHeaderHeightDp = 48
        const val keyboardToolbarBudgetDp = 48
        const val menuWidthDp = 48
        const val pickerCellCornerDp = 6
        const val pickerChipCornerDp = 6
        const val trackpadOverlayCornerDp = 6
        const val alternateChipCornerDp = 6
        const val imeMenuChipCornerDp = 6
        const val imeMenuPanelCornerDp = 6
        internal val alternateChipMetrics = PopupChipMetrics(17f, 56, 10, 3, alternateChipCornerDp)
        internal val imeMenuChipMetrics = PopupChipMetrics(17f, 56, 10, 3, imeMenuChipCornerDp)
        const val keyVisualCornerDp = 5
        const val panelPaddingDp = 6
        const val horizontalLabelPaddingDp = 8
        const val iconDp = 20
        const val borderDp = 1

        private val black = 0xff000000.toInt()

        /**
         * Original near-black preset. Existing named/custom profiles remain unchanged;
         * the theme store owns initial selection and migration.
         */
        fun nearBlackTheme() = KeyboardTheme.carbon()

        fun from(
            theme: KeyboardTheme,
            typography: KeyboardTypography = KeyboardTypography(),
        ): NativeUiTokens {
            val deck = ColorContrast.composite(theme.deck, black)
            val muted = ColorContrast.mix(ColorContrast.composite(theme.text, deck), deck, 0.70)
            // Keep selected chips subordinate to content, even with a bright theme accent.
            // The accent remains available for text/outline, and original theme colors stay intact.
            val selected = ColorContrast.mix(ColorContrast.composite(theme.accent, deck), deck, 0.26)
            return NativeUiTokens(
                background = theme.deck,
                backgroundFill = theme.deckFill,
                contentSurface = theme.key,
                contentFill = theme.keyFill,
                controlSurface = theme.function,
                controlFill = theme.functionFill,
                primaryText = theme.text,
                mutedText = ColorContrast.readable(muted, theme.text, deck),
                highlightText = ColorContrast.readable(theme.accent, theme.text, deck),
                selectedSurface = selected,
                selectedText = ColorContrast.readable(theme.text, theme.deck, ColorContrast.composite(selected, deck)),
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

    }
}
