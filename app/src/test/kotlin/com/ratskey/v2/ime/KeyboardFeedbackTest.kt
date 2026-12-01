package com.ratskey.v2.ime

import org.junit.Assert.*
import org.junit.Test

class KeyboardFeedbackTest {
    @Test
    fun togglesAreIndependent() {
        val sounds = mutableListOf<Unit>()
        val vibrations = mutableListOf<FeedbackEvent>()
        val feedback = KeyboardFeedback({ sounds.add(Unit) }, { vibrations.add(it) })
        feedback.settings = FeedbackSettings(sound = true, vibration = false)
        feedback.emit(FeedbackEvent.KEY)
        feedback.emit(FeedbackEvent.HOLD)
        assertEquals(1, sounds.size)
        assertTrue(vibrations.isEmpty())
        feedback.settings = FeedbackSettings(sound = false, vibration = true)
        feedback.emit(FeedbackEvent.KEY)
        feedback.emit(FeedbackEvent.HOLD)
        feedback.emit(FeedbackEvent.CURSOR)
        assertEquals(1, sounds.size)
        assertEquals(
            listOf(FeedbackEvent.KEY, FeedbackEvent.HOLD, FeedbackEvent.CURSOR),
            vibrations,
        )
        feedback.settings = FeedbackSettings(false, false)
        feedback.emit(FeedbackEvent.KEY)
        assertEquals(1, sounds.size)
        assertEquals(3, vibrations.size)
    }
}
