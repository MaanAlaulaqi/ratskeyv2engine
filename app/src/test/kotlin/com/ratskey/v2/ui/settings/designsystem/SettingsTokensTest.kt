package com.ratskey.v2.ui.settings.designsystem

import com.ratskey.v2.ui.shared.ColorContrast
import org.junit.Assert.*
import org.junit.Test

class SettingsTokensTest {
    @Test fun unsafeThemeAccentsFallBackAndReadableColorsRemain() {
        val base = SettingsTokens()
        assertEquals(base.highlightText, SettingsTokens.from(0xff000000.toInt()).highlightText)
        assertEquals(base.highlightText, SettingsTokens.from(0x30ff00ff).highlightText)
        val bright = 0xfff0a4d8.toInt()
        assertEquals(bright, SettingsTokens.from(bright).highlightText)
        for (bg in listOf(base.background, base.contentSurface, base.dialogSurface, base.controlSurface, base.selectedSurface, base.pressedSurface)) {
            assertTrue(ColorContrast.ratio(base.primaryText, bg) >= 4.5)
            assertTrue(ColorContrast.ratio(base.mutedText, bg) >= 4.5)
            assertTrue(ColorContrast.ratio(base.highlightText, bg) >= 4.5)
        }
    }
}
