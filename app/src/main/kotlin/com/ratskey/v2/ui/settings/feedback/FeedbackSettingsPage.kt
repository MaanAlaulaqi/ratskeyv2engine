package com.ratskey.v2.ui.settings.feedback

import android.app.Activity
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.SettingsPage
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

internal class FeedbackSettingsPage(
    activity: Activity,
    chrome: SettingsChrome,
    body: LinearLayout,
) : SettingsPage(activity, chrome, body) {
    override fun render() {
        val card = chrome.card(body)
        chrome.addRow(card, toggle("key_sound", label(R.string.settings_sound_on_keypress), false))
        chrome.addRow(card, toggle("key_vibration", label(R.string.settings_vibrate_on_keypress_and_gestures), false))
    }
}
