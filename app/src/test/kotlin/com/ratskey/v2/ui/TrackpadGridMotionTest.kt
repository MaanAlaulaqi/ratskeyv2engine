package com.ratskey.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackpadGridMotionTest {
    @Test fun gridMovesOppositeEdgeWrapsAndStopsOnRelease() {
        val grid = TrackpadGridMotion()
        assertEquals(TrackpadGridMotion.Phase(0f, 0f, false), grid.sample(100, false))
        grid.start(1, -1, 100)
        val first = grid.sample(200, false)
        assertTrue(first.animating)
        assertEquals(.75f, first.x, .001f)
        assertEquals(.25f, first.y, .001f)
        // A repeated accepted tick must not restart the phase.
        grid.start(1, -1, 200)
        val wrapped = grid.sample(600, false)
        assertEquals(first.x, wrapped.x, .001f)
        assertEquals(first.y, wrapped.y, .001f)
        grid.stop()
        assertEquals(wrapped.copy(animating = false), grid.sample(900, false))
        grid.reset()
        assertEquals(TrackpadGridMotion.Phase(0f, 0f, false), grid.sample(1000, false))
    }

    @Test fun reducedMotionFreezesGridWithoutCatchingUp() {
        val grid = TrackpadGridMotion()
        grid.start(0, 1, 100)
        assertFalse(grid.sample(500, true).animating)
        assertEquals(.75f, grid.sample(600, false).y, .001f)
        assertEquals(0f, grid.sample(600, false).x, .001f)
    }
}
