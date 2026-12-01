package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class TrailRenderPolicyTest {
    @Test fun samplingRemainsBoundedAtAnyLength() {
        assertEquals(0, TrailRenderPolicy.sampleCount(0f, 12f))
        assertEquals(2, TrailRenderPolicy.sampleCount(6f, 12f))
        assertEquals(6, TrailRenderPolicy.sampleCount(60f, 12f))
        assertEquals(64, TrailRenderPolicy.sampleCount(Float.MAX_VALUE, 1f))
        assertEquals(4, TrailRenderPolicy.sampleCount(600f, 6f, 4))
        assertEquals(0, TrailRenderPolicy.sampleCount(600f, 6f, 0))
        assertEquals(0, TrailRenderPolicy.sampleCount(Float.NaN, 6f))
    }
    @Test fun visualPathsCannotGrowPastCapDuringLongContact() {
        var count = 1
        repeat(100_000) { i ->
            val discontinuity = i % 5 == 0
            count = TrailRenderPolicy.appendCount(count, discontinuity)
            assertTrue(count in 1..TrailRenderPolicy.MAX_POINTS)
        }
        assertEquals(2, TrailRenderPolicy.appendCount(TrailRenderPolicy.MAX_POINTS, false))
        assertEquals(1, TrailRenderPolicy.appendCount(TrailRenderPolicy.MAX_POINTS, true))
    }
    @Test fun classicLifetimeAndReducedMotion() {
        assertEquals(1f, TrailRenderPolicy.fade(20000, 0, false), .0001f)
        assertEquals(.5f, TrailRenderPolicy.fade(50, 100, false), .0001f)
        assertEquals(1f, TrailRenderPolicy.fade(50, 100, true), .0001f)
        assertEquals(0f, TrailRenderPolicy.fade(100, 100, true), .0001f)
        assertEquals(0f, TrailRenderPolicy.fade(200, 100, false), .0001f)
    }
    @Test fun alternatingGlyphsPreserveEmojiSequences() {
        assertEquals(listOf("✨", "👩‍💻", "🐾"), TrailRenderPolicy.glyphSequence("✨|👩‍💻|🐾"))
        assertEquals(listOf("✦"), TrailRenderPolicy.glyphSequence("||"))
        assertEquals(8, TrailRenderPolicy.glyphSequence((1..20).joinToString("|")).size)
    }
    @Test fun opacityMultipliesColorAndFade() {
        assertEquals(255, TrailRenderPolicy.alpha(255, 100, 1f))
        assertEquals(64, TrailRenderPolicy.alpha(255, 50, .5f))
        assertEquals(0, TrailRenderPolicy.alpha(255, 0, .5f))
        assertEquals(128, TrailRenderPolicy.alpha(128, 100, 1f))
    }
}
