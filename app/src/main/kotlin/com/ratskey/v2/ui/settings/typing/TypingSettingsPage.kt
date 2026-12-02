package com.ratskey.v2.ui.settings.typing

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import com.ratskey.v2.R
import com.ratskey.v2.data.AdaptiveWordStore
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.ui.FieldConfigurationActivity
import com.ratskey.v2.ui.settings.SettingsPage
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

internal class TypingSettingsPage(
    activity: Activity,
    chrome: SettingsChrome,
    body: LinearLayout,
) : SettingsPage(activity, chrome, body) {
    override fun render() {
        val ranking = chrome.card(body)
        chrome.addRow(ranking, toggle(TypingPreferences.ADAPTIVE_RANKING_KEY,
            label(R.string.settings_adaptive_word_ranking), true))
        ranking.addView(chrome.text(label(R.string.settings_adaptive_ranking_privacy_note), 13f, muted = true))
        lateinit var reset: Button
        reset = button(label(R.string.settings_reset_learned_rankings)) { confirmReset(reset) }
        chrome.addRow(ranking, reset)

        val fields = chrome.card(body)
        chrome.addRow(fields, button(label(R.string.settings_per_text_field_type_configuration)) {
            activity.startActivity(Intent(activity, FieldConfigurationActivity::class.java))
        })
    }

    private fun confirmReset(control: Button) {
        AlertDialog.Builder(activity).setTitle(label(R.string.settings_reset_rankings_confirm))
            .setMessage(label(R.string.settings_reset_rankings_confirm_note))
            .setNegativeButton(label(R.string.action_cancel), null)
            .setPositiveButton(label(R.string.action_reset)) { _, _ ->
                control.isEnabled = false
                control.text = label(R.string.settings_resetting_learned_rankings)
                AdaptiveWordStore.get(activity.applicationContext).reset { persisted ->
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        control.isEnabled = true
                        control.text = label(if (persisted) R.string.settings_reset_learned_rankings
                            else R.string.settings_reset_failed_retry)
                        Toast.makeText(activity, label(if (persisted) R.string.settings_learned_rankings_reset
                            else R.string.settings_reset_rankings_failure), Toast.LENGTH_LONG).show()
                    }
                }
                // Notify a live IME only after the store has invalidated the current generation.
                val key = TypingPreferences.ADAPTIVE_RESET_REVISION_KEY
                prefs.edit().putLong(key, prefs.getLong(key, 0L) + 1L).apply()
            }.show().also(chrome::styleDialog)
    }
}
