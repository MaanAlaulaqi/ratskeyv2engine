package com.ratskey.v2.ui.settings.appearance

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.widget.Button
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.KeyboardHeightPolicy
import com.ratskey.v2.ui.KeyboardTypography
import com.ratskey.v2.ui.ThemeManagerActivity
import com.ratskey.v2.ui.heightLabel
import com.ratskey.v2.ui.settings.SettingsPage
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewCache
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewView
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import com.ratskey.v2.ui.settings.designsystem.SettingsTokens
import com.ratskey.v2.ui.showTypographyDialog

internal class AppearanceSettingsPage(
    activity: Activity,
    chrome: SettingsChrome,
    body: LinearLayout,
) : SettingsPage(activity, chrome, body) {
    private val themes = ThemeStore(activity)
    private val layouts = LayoutRepository(activity)
    private val selection = KeyboardSelection(prefs, layouts)
    private lateinit var preview: KeyboardPreviewView
    private lateinit var themeButton: Button
    private lateinit var densityButton: Button
    private lateinit var heightButton: Button
    private var resumed = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        activity.runOnUiThread {
            if (resumed && !activity.isDestroyed) {
                if (KeyboardSelection.isSelectionPreference(key)) refreshTheme()
                if (key == "picker_density" || KeyboardHeightPolicy.isPreference(key)) refreshSizing()
                if (KeyboardTypography.isPreference(key)) refreshTheme()
            }
        }
    }

    override fun render() {
        val appearance = chrome.card(body)
        themeButton = button("") {
            activity.startActivity(Intent(activity, ThemeManagerActivity::class.java))
        }
        densityButton = button("") { chooseDensity() }
        heightButton = button("") {
            prefs.edit().putInt(heightPreferenceKey(), 0).remove(KeyboardHeightPolicy.LEGACY_DP_KEY).apply()
            refreshSizing()
        }
        chrome.addRow(appearance, themeButton)
        chrome.addRow(appearance, button(label(R.string.settings_keyboard_text_size)) {
            showTypographyDialog(activity, prefs) { refreshTheme() }
        })
        appearance.addView(chrome.text(label(R.string.settings_appearance_defaults_note), 12f, muted = true))
        chrome.addRow(appearance, densityButton)
        chrome.addRow(appearance, heightButton)
        appearance.addView(chrome.text(label(R.string.settings_keyboard_height_note), 13f, muted = true))

        preview = KeyboardPreviewView(activity, KeyboardPreviewCache(activity, layouts)).apply {
            contentDescription = label(R.string.preview_sample_keyboard_appearance)
        }
        body.addView(preview, LinearLayout.LayoutParams(-1, -2))
        val chromeCard = chrome.card(body, label(R.string.settings_chrome_heading))
        chrome.addRow(chromeCard, chrome.toggle(label(R.string.settings_follow_theme_accent),
            prefs.getBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, false)) { enabled ->
            prefs.edit().putBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, enabled).apply()
            activity.recreate()
        })
        chromeCard.addView(chrome.text(label(R.string.settings_follow_theme_accent_note), 13f, muted = true))

        refreshTheme()
        refreshSizing()
    }

    private fun heightPreferenceKey() = KeyboardHeightPolicy.preferenceKey(
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
    )

    private fun refreshSizing() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        densityButton.text = activity.getString(R.string.settings_symbol_density_value,
            label(if (comfortable) R.string.density_comfortable else R.string.density_compact))
        val step = KeyboardHeightPolicy.normalize(prefs.getInt(heightPreferenceKey(), 0))
        heightButton.text = if (step > 0) activity.getString(R.string.settings_reset_height, activity.heightLabel(step))
            else label(R.string.settings_height_smallest)
        heightButton.isEnabled = step > 0
        heightButton.alpha = if (step > 0) 1f else .8f
        refreshTheme()
    }

    private fun chooseDensity() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        chrome.choose(label(R.string.symbol_density),
            listOf(label(R.string.settings_compact_more_items), label(R.string.settings_comfortable_larger_targets)),
            if (comfortable) 1 else 0) { index ->
            prefs.edit().putString("picker_density", if (index == 1) "comfortable" else "compact").apply()
            refreshSizing()
        }
    }

    private fun refreshTheme() {
        val active = themes.active()
        val state = selection.current()
        preview.show(active, state, KeyboardTypography.read(prefs, active.appearance.typography),
            prefs.getInt(heightPreferenceKey(), 0))
        themeButton.text = activity.getString(R.string.settings_theme_profiles_value, active.name)
    }

    override fun resume() {
        resumed = true
        prefs.registerOnSharedPreferenceChangeListener(listener)
        refreshTheme()
        refreshSizing()
    }

    override fun pause() {
        resumed = false
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
