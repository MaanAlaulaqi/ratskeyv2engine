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
    fun smallestIsExactlyTheAcceptedAutomaticGeometry() {
        assertEquals(113, KeyboardHeightPolicy.rowHeightPx(0, 4, 113, 650))
        assertEquals(113, KeyboardHeightPolicy.rowHeightPx(0, 5, 113, 650))
    }

    @Test
    fun threeModestIncreasesThenFourthSwipeResets() {
        var step = 0
        val heights = mutableListOf<Int>()
        repeat(4) {
            step = KeyboardHeightPolicy.nextLevel(step)
            heights += KeyboardHeightPolicy.rowHeightPx(step, 4, 100, 700)
        }
        assertEquals(listOf(106, 112, 118, 100), heights)
        assertEquals(0, step)
    }

    @Test
    fun invalidOrLegacyAbsoluteValuesCannotEnlargeKeyboard() {
        for (value in listOf(-1, 4, 400, Int.MAX_VALUE)) {
            assertEquals(0, KeyboardHeightPolicy.normalize(value))
            assertEquals(100, KeyboardHeightPolicy.rowHeightPx(value, 4, 100, 700))
        }
    }

    @Test
    fun repeatedCyclesNeverAccumulateAndRespectScreenBudget() {
        var step = 0
        repeat(100) {
            step = KeyboardHeightPolicy.nextLevel(step)
            val row = KeyboardHeightPolicy.rowHeightPx(step, 4, 100, 440)
            assertTrue(row in 100..110)
        }
        assertEquals(0, step)
        assertNotEquals(KeyboardHeightPolicy.preferenceKey(false), KeyboardHeightPolicy.preferenceKey(true))
    }

    @Test
    fun screenBudgetReservesFixedToolbarAndLeavesEditorSpace() {
        assertEquals(1144, KeyboardHeightPolicy.screenBudgetPx(2000, false, 96))
        assertEquals(584, KeyboardHeightPolicy.screenBudgetPx(1000, true, 96))
        assertEquals(1, KeyboardHeightPolicy.screenBudgetPx(20, true, 100))
    }
}
