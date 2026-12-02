package com.ratskey.v2.ime

import org.junit.Assert.*
import org.junit.Test

class SelectionStateTest {
    @Test
    fun composingReplacementAndDelimiterCallbacksAreExpected() {
        val state = SelectionState()
        state.reset(0, 0)
        state.replaceText(1, true)
        state.replaceText(3, true)
        state.finishComposition()
        state.replaceText(1, false)
        assertFalse(state.update(1, 1))
        assertFalse(state.update(3, 3))
        assertFalse(state.update(4, 4))
        assertTrue(state.update(0, 0))
    }

    @Test
    fun coalescedCallbacksDoNotInvalidatePendingEdits() {
        val state = SelectionState()
        state.reset(5, 5)
        state.replaceText(1, true)
        state.replaceText(2, true)
        state.replaceText(4, true)
        assertFalse(state.update(9, 9))
        state.finishComposition()
        state.deleteBefore(4)
        state.replaceText(3, false)
        assertFalse(state.update(8, 8))
        assertTrue(state.update(2, 4))
    }

    @Test
    fun delayedAcknowledgementsDoNotDiscardTheCurrentWord() {
        val state = SelectionState()
        state.reset(0, 0)
        state.replaceText(1, true)
        state.replaceText(3, true)
        assertFalse(state.update(0, 0, 3, 3))
        // A delayed duplicate notification for the preceding composition is not a cursor move.
        assertFalse(state.update(0, 0, 1, 1))
        assertFalse(state.update(1, 1, 3, 3))
        // A real movement away from the latest cursor must still invalidate the composition.
        assertTrue(state.update(3, 3, 1, 1))
    }

    @Test
    fun sameEditorRestartKeepsCompositionOriginAndPendingOffsets() {
        val state = SelectionState()
        state.reset(5, 5)
        state.replaceText(1, true)
        assertTrue(state.canResume(6, 6))
        state.restoreComposition(6, 1)
        state.replaceText(5, true)
        assertFalse(state.update(6, 6, 10, 10))
        assertFalse(state.canResume(2, 2))
    }

    @Test
    fun editorControlledDeleteAndPasteMayReportUnknownOffsets() {
        val state = SelectionState()
        state.reset(12, 12)
        state.acceptUnknownUpdate()
        assertFalse(state.update(7, 7))
        assertTrue(state.update(3, 3))
    }

    @Test
    fun noOpRawAcknowledgementDoesNotSuppressLaterExternalMove() {
        val state = SelectionState()
        state.reset(4, 4)
        state.acceptUnknownUpdate()
        assertFalse(state.update(4, 4, 4, 4))
        assertTrue(state.update(4, 4, 2, 2))
    }

    @Test
    fun editorControlledEditSupersedesOldOptimisticAcknowledgements() {
        val state = SelectionState()
        state.reset(0, 0)
        state.replaceText(2, false)
        state.replaceText(2, false)
        state.acceptUnknownUpdate()
        assertFalse(state.update(4, 4, 2, 2))
        assertEquals(2, state.cursorEnd)
        assertTrue(state.update(2, 2, 1, 1))
    }

    @Test
    fun backwardsTrackpadSelectionSurvivesNormalizedAndDelayedAcknowledgements() {
        val state = SelectionState()
        state.reset(8, 8)
        state.expectTrackpadSelection(8, 4)
        state.expectTrackpadSelection(8, 2)
        assertFalse(state.update(8, 8, 2, 8))
        assertFalse(state.update(8, 8, 4, 8))
        assertFalse(state.update(2, 8, 8, 2))
        state.expectTrackpadSelection(8, 10)
        assertFalse(state.update(2, 8, 8, 10))
        assertTrue(state.update(8, 10, 3, 3))
    }

    @Test
    fun trackpadRangeAcknowledgementsAreExpectedAndReplacementUsesRangeStart() {
        val state = SelectionState()
        state.reset(8, 8)
        state.expectSelection(3, 8)
        state.expectSelection(1, 8)
        assertFalse(state.update(8, 8, 1, 8))
        assertFalse(state.update(8, 8, 3, 8))
        state.replaceText(2, false)
        assertFalse(state.update(1, 8, 3, 3))
        assertEquals(3, state.cursorEnd)
    }
}
