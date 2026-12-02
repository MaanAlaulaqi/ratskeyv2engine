package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class TrackpadContactsTest {
    @Test
    fun secondaryFingerTakesOverWithoutJumpAndReturnsToAnchor() {
        val state = TrackpadContacts(12f, 100f, 300)
        state.start(7, 10f, 20f, 0)
        assertEquals(TrackpadContacts.Delta(5f, 0f), state.move(7, 15f, 20f))
        assertFalse(state.down(2, 100f, 50f, 20))
        assertNull(state.move(7, 30f, 20f))
        assertEquals(TrackpadContacts.Delta(5f, -5f), state.move(2, 105f, 45f))
        state.up(2, 60)
        assertEquals(TrackpadContacts.Delta(1f, 0f), state.move(7, 31f, 20f))
        assertTrue(state.active)
    }

    @Test
    fun secondTapStartsSelectionAndReleaseEndsOnlySelection() {
        val state = TrackpadContacts(12f, 100f, 300)
        state.start(7, 10f, 20f, 0)
        state.down(2, 50f, 50f, 50)
        state.up(2, 80)
        assertTrue(state.down(2, 51f, 50f, 150))
        assertTrue(state.selecting)
        assertEquals(TrackpadContacts.Delta(0f, 50f), state.move(2, 51f, 100f))
        assertNull(state.move(7, 10f, 35f))
        assertEquals(TrackpadContacts.Delta(0f, -25f), state.move(2, 51f, 75f))
        assertTrue(state.up(2, 400))
        assertFalse(state.selecting)
        assertTrue(state.active)
        state.down(2, 50f, 50f, 500)
        state.up(2, 540)
        assertTrue(state.down(2, 52f, 51f, 600))
    }

    @Test
    fun gracePeriodAndRecontact() {
        val state = TrackpadContacts(12f, 100f, 300)
        state.start(7, 10f, 20f, 0)
        state.up(7, 200)
        assertTrue(state.active)
        assertFalse(state.expired(279))
        assertTrue(state.expired(280))
        state.down(3, 50f, 60f, 240)
        assertFalse(state.expired(300))
        assertEquals(TrackpadContacts.Delta(1f, 0f), state.move(3, 51f, 60f))
    }

    @Test
    fun movedTapDoesNotArmSelection() {
        val state = TrackpadContacts(12f, 100f, 300)
        state.start(7, 10f, 20f, 0)
        state.down(2, 50f, 50f, 50)
        state.move(2, 100f, 50f)
        state.up(2, 80)
        assertFalse(state.down(2, 50f, 50f, 150))
    }
}
