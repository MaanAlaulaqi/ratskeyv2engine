package com.ratskey.v2.ui

import com.ratskey.v2.data.FillMode
import com.ratskey.v2.data.ThemeFill
import com.ratskey.v2.ui.shared.ColorContrast
import org.junit.Assert.*
import org.junit.Test

class NativeUiTokensTest {
    @Test
    fun carbonThemeHasReadableLabelsOnEverySolidSurface() {
        val theme = NativeUiTokens.nearBlackTheme()
        assertEquals("Carbon", theme.name)
        listOf(theme.deck, theme.key, theme.function, theme.pressed).forEach { surface ->
            assertTrue(ColorContrast.ratio(theme.text, surface) >= 4.5)
        }
        val tokens = NativeUiTokens.from(theme)
        assertTrue(ColorContrast.ratio(tokens.mutedText, theme.deck) >= 4.5)
        assertTrue(ColorContrast.ratio(tokens.highlightText, theme.deck) >= 4.5)
        assertTrue(ColorContrast.ratio(tokens.selectedText, tokens.selectedSurface) >= 4.5)
        assertTrue(theme.deck != theme.key)
        assertTrue(theme.key != theme.function)
        assertTrue(theme.pressed != theme.function)
        assertTrue(tokens.selectedSurface != theme.accent)
        assertTrue(tokens.selectedSurface != theme.deck)
        assertTrue(ColorContrast.ratio(theme.text, tokens.selectedSurface) >= 4.5)
    }

    @Test
    fun tokensPreserveCustomColorsAndContinuousGradients() {
        val theme = NativeUiTokens.nearBlackTheme().copy(
            name = "Custom",
            deck = 0xfff5f5f5.toInt(),
            key = 0xffd8d8d8.toInt(),
            function = 0xffbcbcbc.toInt(),
            text = 0xff101010.toInt(),
            deckFill = ThemeFill(
                mode = FillMode.LINEAR,
                continuous = true,
                colors = listOf(0xffeeeeee.toInt(), 0xffffffff.toInt())
            ),
            keyFill = ThemeFill(
                mode = FillMode.RADIAL,
                colors = listOf(0xffcccccc.toInt(), 0xffeeeeee.toInt())
            )
        )
        val typography = KeyboardTypography(58, 16, 20, 19)
        val tokens = NativeUiTokens.from(theme, typography)
        assertEquals(theme.deck, tokens.background)
        assertEquals(theme.key, tokens.contentSurface)
        assertEquals(theme.function, tokens.controlSurface)
        assertEquals(theme.deckFill, tokens.backgroundFill)
        assertEquals(theme.keyFill, tokens.contentFill)
        assertEquals(theme.functionFill, tokens.controlFill)
        assertEquals(theme.text, tokens.primaryText)
        assertEquals(theme.pressed, tokens.pressedSurface)
        assertEquals(typography, tokens.typography)
    }

    @Test
    fun contrastChecksAccountForTranslucentText() {
        assertEquals(1.0, ColorContrast.ratio(0x00ffffff, 0xff000000.toInt()), 0.0001)
        assertEquals(21.0, ColorContrast.ratio(0xffffffff.toInt(), 0xff000000.toInt()), 0.0001)
    }

    @Test
    fun compactGridTargetsNineEmojiAndFourEmoteColumnsAt430Dp() {
        val emoji = NativeUiTokens.pickerGrid(430, emotes = false, PickerDensity.COMPACT)
        val emote = NativeUiTokens.pickerGrid(430, emotes = true, PickerDensity.COMPACT)
        assertEquals(9, emoji.columns)
        assertEquals(4, emote.columns)
        assertTrue(emoji.cellHeightDp >= 44)
        assertTrue(emote.cellHeightDp >= 44)
    }

    @Test
    fun comfortableAndLargeFontModesReduceDensityWithoutTinyTargets() {
        val compact = NativeUiTokens.pickerGrid(360, false, PickerDensity.COMPACT)
        val comfortable = NativeUiTokens.pickerGrid(360, false, PickerDensity.COMFORTABLE)
        val largeFont = NativeUiTokens.pickerGrid(360, false, PickerDensity.COMPACT, 2f)
        assertTrue(compact.columns > comfortable.columns)
        assertTrue(comfortable.cellHeightDp >= 48)
        assertTrue(largeFont.columns < compact.columns)
        assertTrue(largeFont.cellHeightDp >= 48)
        assertEquals(1, NativeUiTokens.pickerGrid(30, false).columns)
        assertTrue(NativeUiTokens.pickerGrid(1200, false).columns <= 10)
    }

    @Test
    fun roleMetricsPreserveExistingGeometryAndAppearance() {
        assertEquals(48, NativeUiTokens.imeToolbarHeightDp)
        assertEquals(48, NativeUiTokens.pickerHeaderHeightDp)
        assertEquals(48, NativeUiTokens.keyboardToolbarBudgetDp)
        assertEquals(48, NativeUiTokens.menuWidthDp)
        assertEquals(6, NativeUiTokens.pickerCellCornerDp)
        assertEquals(6, NativeUiTokens.pickerChipCornerDp)
        assertEquals(6, NativeUiTokens.trackpadOverlayCornerDp)
        assertEquals(6, NativeUiTokens.imeMenuPanelCornerDp)
        val expected = PopupChipMetrics(17f, 56, 10, 3, 6)
        assertEquals(expected, NativeUiTokens.alternateChipMetrics)
        assertEquals(expected, NativeUiTokens.imeMenuChipMetrics)
        assertNotSame(NativeUiTokens.alternateChipMetrics, NativeUiTokens.imeMenuChipMetrics)
    }
}
