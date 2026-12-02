package com.ratskey.v2.ui.settings.designsystem

import com.ratskey.v2.ui.shared.ColorContrast
import org.junit.Assert.*
import org.junit.Test

class SettingsTokensTest {
    @Test fun exactAccentIsRetainedAndTextRemainsReadableInBothModes() {
        val shades = listOf(null, 0xff000000.toInt(), 0xffFF0095.toInt(),
            0x30ff00ff, 0xfff0a4d8.toInt(), 0xffffffff.toInt())
        for (dark in listOf(true, false)) for (shade in shades) {
            val tokens = SettingsTokens.from(shade, dark)
            assertEquals((shade ?: SettingsTokens.DEFAULT_ACCENT) or 0xff000000.toInt(), tokens.accent)
            assertEquals(dark, tokens.isDark)
            for (bg in listOf(tokens.background, tokens.contentSurface, tokens.dialogSurface,
                tokens.controlSurface, tokens.selectedSurface, tokens.pressedSurface)) {
                assertTrue("primary $dark $shade", ColorContrast.ratio(tokens.primaryText, bg) >= 4.5)
                assertTrue("muted $dark $shade", ColorContrast.ratio(tokens.mutedText, bg) >= 4.5)
                assertTrue("accent $dark $shade", ColorContrast.ratio(tokens.highlightText, bg) >= 4.5)
            }
        }
        assertEquals(0xffff0095.toInt(), SettingsTokens.DEFAULT_ACCENT)
        assertNotEquals(SettingsTokens.from(null, true).background, SettingsTokens.from(null, false).background)
    }
}
