package com.ratskey.v2.ui.settings.language

import android.app.Activity
import android.content.SharedPreferences
import android.widget.Button
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.layoutLabel
import com.ratskey.v2.ui.settings.SettingsPage
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

/** Language/layout preferences remain the same source used by the live keyboard. */
internal class LanguageSettingsPage(
    activity: Activity,
    chrome: SettingsChrome,
    body: LinearLayout,
) : SettingsPage(activity, chrome, body) {
    private val layouts = LayoutRepository(activity)
    private val selection = KeyboardSelection(prefs, layouts)
    private lateinit var languageButton: Button
    private lateinit var layoutButton: Button
    private var resumed = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (KeyboardSelection.isSelectionPreference(key)) activity.runOnUiThread {
            if (resumed && !activity.isDestroyed) refresh()
        }
    }

    override fun render() {
        val card = chrome.card(body)
        languageButton = button("") { chooseLanguage() }
        layoutButton = button("") { chooseLayout() }
        chrome.addRow(card, languageButton)
        chrome.addRow(card, layoutButton)
        refresh()
    }

    private fun refresh() {
        val state = selection.current()
        languageButton.text = activity.getString(R.string.settings_language_value, state.language.name)
        layoutButton.text = activity.getString(R.string.settings_layout_value, activity.layoutLabel(state.layout))
        layoutButton.isEnabled = state.language.latin
        layoutButton.alpha = if (state.language.latin) 1f else .6f
    }

    private fun chooseLanguage() {
        val options = layouts.languages
        chrome.choose(label(R.string.keyboard_language), options.map { it.name },
            options.indexOfFirst { it.code == selection.current().language.code }) { index ->
            selection.selectLanguage(options[index])
            refresh()
        }
    }

    private fun chooseLayout() {
        val options = KeyboardSelection.choices.keys.toList()
        chrome.choose(label(R.string.keyboard_layout), options.map { activity.layoutLabel(it) },
            options.indexOf(selection.current().layout)) { index ->
            selection.selectLayout(options[index])
            refresh()
        }
    }

    override fun resume() {
        resumed = true
        prefs.registerOnSharedPreferenceChangeListener(listener)
        refresh()
    }

    override fun pause() {
        resumed = false
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
