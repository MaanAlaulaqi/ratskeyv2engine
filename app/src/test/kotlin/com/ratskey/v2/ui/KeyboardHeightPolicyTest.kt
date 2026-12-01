package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test

class KeyboardHeightPolicyTest {
    @Test
    fun qualifyingResizeIsUpwardAndStrictlyNearVertical() {
        assertTrue(KeyboardHeightPolicy.isResizeDrag(0f, -51f, 40f))
        assertTrue(KeyboardHeightPolicy.isResizeDrag(12f, -51f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(14f, -51f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(0f, 70f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(35f, -35f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(0f, -49f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(1f, -2f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(Float.NaN, -100f, 40f))
    }

    @Test
    fun resizeConeDoesNotOverlapExistingHorizontalWordDeletion() {
        for (dx in -200..200 step 10) {
            for (dy in -200..200 step 10) {
                val resize = KeyboardHeightPolicy.isResizeDrag(dx.toFloat(), dy.toFloat(), 40f)
                val deleteWord = EditingGestures.deletesWord(dx.toFloat(), dy.toFloat(), 40f)
                assertFalse("dx=$dx dy=$dy", resize && deleteWord)
            }
        }
        assertFalse(KeyboardHeightPolicy.isResizeDrag(-80f, 0f, 40f))
        assertFalse(KeyboardHeightPolicy.isResizeDrag(80f, 0f, 40f))
    }

    @Test
    fun autoHeightIsExactlyTheExistingRowGeometry() {
        assertEquals(113, KeyboardHeightPolicy.rowHeightPx(0, 2.5f, 4, 113, 650))
        assertEquals(113, KeyboardHeightPolicy.rowHeightPx(0, 2.5f, 5, 113, 650))
    }

    @Test
    fun customHeightKeepsRowsUsableAndWithinAvailableBudget() {
        assertEquals(96, KeyboardHeightPolicy.rowHeightPx(10, 2f, 4, 100, 700))
        assertEquals(175, KeyboardHeightPolicy.rowHeightPx(1000, 2f, 4, 100, 700))
        assertEquals(64, KeyboardHeightPolicy.rowHeightPx(1000, 2f, 5, 100, 320))
        assertEquals(53, KeyboardHeightPolicy.rowHeightPx(1000, 2f, 6, 100, 320))
    }

    @Test
    fun requestedTotalHeightResolvesToSharedIntegerRowsInDifferentLayouts() {
        val requestedDp = 280
        val fourRows = KeyboardHeightPolicy.rowHeightPx(requestedDp, 2f, 4, 110, 700)
        val fiveRows = KeyboardHeightPolicy.rowHeightPx(requestedDp, 2f, 5, 110, 700)
        assertEquals(560, fourRows * 4)
        assertEquals(560, fiveRows * 5)
        assertTrue(KeyboardHeightPolicy.rowHeightPx(283, 2f, 5, 110, 700) * 5 <= 700)
    }

    @Test
    fun upwardDragIncreasesPreferenceButClampsAtScreenLimit() {
        val request = KeyboardHeightPolicy.requestedFromDrag(400, -100f, 2f, 4, 600)
        assertEquals(250, request)
        assertEquals(125, KeyboardHeightPolicy.rowHeightPx(request, 2f, 4, 100, 600))
        val capped = KeyboardHeightPolicy.requestedFromDrag(400, -1000f, 2f, 4, 600)
        assertEquals(300, capped)
        assertEquals(600, KeyboardHeightPolicy.rowHeightPx(capped, 2f, 4, 100, 600) * 4)
    }

    @Test
    fun screenBudgetReservesFixedToolbarAndLeavesEditorSpace() {
        assertEquals(1144, KeyboardHeightPolicy.screenBudgetPx(2000, false, 96))
        assertEquals(584, KeyboardHeightPolicy.screenBudgetPx(1000, true, 96))
        assertEquals(1, KeyboardHeightPolicy.screenBudgetPx(20, true, 100))
    }
}
