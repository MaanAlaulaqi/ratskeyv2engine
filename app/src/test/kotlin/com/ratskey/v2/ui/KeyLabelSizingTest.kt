package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class KeyLabelSizingTest {
    @Test fun defaultDoublesLegacySizeAndPreservesCustomScale() {
        assertEquals(42, KeyboardTypography().keySp)
        assertEquals(42, KeyboardTypography.resolveKeySize(null, null))
        assertEquals(28, KeyboardTypography.resolveKeySize(null, 14))
        assertEquals(56, KeyboardTypography.resolveKeySize(null, 28))
        assertEquals(48, KeyboardTypography.resolveKeySize(null, 24))
        assertEquals(36, KeyboardTypography.resolveKeySize(36, 24))
    }

    @Test fun fitUsesActualGlyphBoundsRatherThanRowHeightFraction() {
        assertEquals(42f, KeyLabelSizing.fit(42f, 25f, 29f, 33f, 36f), .001f)
        assertEquals(35f, KeyLabelSizing.fit(42f, 36f, 30f, 30f, 36f), .001f)
        assertEquals(31.5f, KeyLabelSizing.fit(42f, 22f, 48f, 33f, 36f), .001f)
    }

    @Test fun fittingNeverEnlargesBeyondRequestedSize() {
        assertEquals(42f, KeyLabelSizing.fit(42f, 10f, 15f, 100f, 100f), .001f)
    }
}
