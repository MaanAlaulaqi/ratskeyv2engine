package com.ratskey.v2.ime

/** Feedback has no dependency on input recognition or editor state. */
enum class FeedbackEvent {
    KEY,
    HOLD,
    CURSOR,
}

internal data class FeedbackSettings(val sound: Boolean = false, val vibration: Boolean = false)

internal class KeyboardFeedback(
    private val sound: () -> Unit,
    private val haptic: (FeedbackEvent) -> Unit,
) {
    var settings = FeedbackSettings()

    fun emit(event: FeedbackEvent) {
        if (settings.sound && event == FeedbackEvent.KEY) sound()
        if (settings.vibration) haptic(event)
    }
}
