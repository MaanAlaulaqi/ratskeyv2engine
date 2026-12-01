package com.ratskey.v2.data

import org.junit.Assert.*
import org.junit.Test

class AppearanceProfileTest {
    @Test fun legacyProfileRetainsGlobalTypographyDensityAndClassicPaint() {
        val theme = KeyboardTheme.carbon()
        val profile = theme.appearance
        assertNull(profile.typography)
        assertNull(profile.density)
        assertEquals(FontChoice(), profile.keyFont)
        assertEquals(FontChoice(), profile.candidateFont)
        assertEquals(KeyAppearance(5f, 1.5f, .7f), profile.keys)
        assertEquals(TrailStyle.CLASSIC, profile.firstTrail.style)
        assertEquals(0xff41d3e2.toInt(), profile.firstTrail.color)
        assertEquals(0xffbf8cff.toInt(), profile.secondTrail.color)
        assertEquals(2f, profile.firstTrail.thicknessDp)
        assertEquals(100, profile.firstTrail.opacity)
        assertEquals(0, profile.firstTrail.fadeMs)
        assertEquals(profile, profile.normalized())
    }

    @Test fun inputBoundsAreSafeAndNormalizationIsIdempotent() {
        val profile = AppearanceProfile(
            typography = ProfileTypography(1, 999, -1, 0),
            keyFont = FontChoice("invalid/path", 1000),
            candidateFont = FontChoice("courier-prime", 1),
            keys = KeyAppearance(Float.NaN, Float.POSITIVE_INFINITY, 999f),
            density = SymbolDensity.COMFORTABLE,
            firstTrail = TrailSettings(
                style = TrailStyle.EMOJI,
                thicknessDp = -20f, particleSizeDp = 999f,
                opacity = 999, glow = -1, spacingDp = Float.NaN,
                fadeMs = Int.MAX_VALUE, glyph = "🦝".repeat(100) + "\n",
            ),
        ).normalized()
        assertEquals(ProfileTypography(14, 16, 14, 12), profile.typography)
        assertEquals(FontChoice("system", 900), profile.keyFont)
        assertEquals(FontChoice("courier-prime", 100), profile.candidateFont)
        assertEquals(KeyAppearance(5f, 1.5f, 3f), profile.keys)
        assertEquals(1f, profile.firstTrail.thicknessDp)
        assertEquals(32f, profile.firstTrail.particleSizeDp)
        assertEquals(100, profile.firstTrail.opacity)
        assertEquals(0, profile.firstTrail.glow)
        assertEquals(12f, profile.firstTrail.spacingDp)
        assertEquals(1200, profile.firstTrail.fadeMs)
        assertEquals("🦝".repeat(24), profile.firstTrail.glyph)
        assertEquals(profile, profile.normalized())
    }

    @Test fun validMultiCodepointDecorationIsKeptAndBlankControlGlyphReplaced() {
        val glyph = "👨‍👩‍👧‍👦"
        assertEquals(glyph, TrailSettings(glyph = glyph).normalized().glyph)
        assertEquals("✦", TrailSettings(glyph = "\n\t").normalized().glyph)
        assertEquals("✨", TrailSettings(glyph = "\n✨\t").normalized().glyph)
    }

    @Test fun allTrailStylesHaveStableNames() {
        assertEquals(setOf("CLASSIC", "NEON", "DOTTED", "SPARKLES", "CHARACTERS", "EMOJI", "COMET", "RAINBOW", "OFF"), TrailStyle.entries.map { it.name }.toSet())
    }
}
