package com.ratskey.v2.ui

import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import com.ratskey.v2.ui.settings.designsystem.SettingsTokens

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.data.forTypingLanguage
import com.ratskey.v2.data.AdaptiveWordStore
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey

class SetupActivity : Activity() {
    private lateinit var panel: LinearLayout
    private lateinit var preview: GestureKeyboardView
    private lateinit var themeButton: Button
    private lateinit var themes: ThemeStore
    private lateinit var layouts: LayoutRepository
    private lateinit var selection: KeyboardSelection
    private lateinit var languageButton: Button
    private lateinit var layoutButton: Button
    private lateinit var densityButton: Button
    private lateinit var heightButton: Button
    private val chrome by lazy { SettingsTokens.forContext(this) }
    private val selectionListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (KeyboardSelection.isSelectionPreference(key) && ::preview.isInitialized)
                preview.post { refreshSelection() }
            if ((key == "picker_density" || KeyboardHeightPolicy.isPreference(key)) && ::heightButton.isInitialized)
                heightButton.post { refreshSizing() }
        }
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        themes = ThemeStore(this)
        layouts = LayoutRepository(this)
        selection = KeyboardSelection(prefs, layouts)
        panel =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(24))
                setBackgroundColor(chrome.background)
            }
        fun heading(value: String, size: Float = 20f, muted: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(if (muted) chrome.mutedText else chrome.primaryText)
                setPadding(0, dp(4), 0, dp(4))
            }
        panel.addView(heading("RatsKey", 30f))
        panel.addView(heading(getString(R.string.settings_v2_offline_two_finger_typing), 15f, muted = true))
        val testing = section(getString(R.string.settings_test_input))
        testing.addView(
            EditText(this).apply {
                id = android.R.id.input
                isSaveEnabled = false
                hint = getString(R.string.settings_try_two_finger_swiping_here)
                setTextColor(chrome.primaryText)
                setHintTextColor(chrome.mutedText)
                backgroundTintList = ColorStateList.valueOf(chrome.border)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 2
            },
            LinearLayout.LayoutParams(-1, -2),
        )
        testing.addView(
            EditText(this).apply {
                id = android.R.id.edit
                isSaveEnabled = false
                hint = getString(R.string.settings_dummy_password_test)
                setTextColor(chrome.primaryText)
                setHintTextColor(chrome.mutedText)
                backgroundTintList = ColorStateList.valueOf(chrome.border)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            },
            LinearLayout.LayoutParams(-1, -2),
        )
        val setup = section(getString(R.string.settings_keyboard_setup))
        setup.addView(
            button(getString(R.string.settings_enable_keyboard)) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        )
        setup.addView(
            button(getString(R.string.keyboard_select)) {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
        )
        setup.addView(preferenceSwitch(
            KeyboardDisplayBar.SYSTEM_CONTROLS_KEY,
            getString(R.string.settings_keyboard_switching_and_hide_toolbar_page),
            true,
        ))
        val input = section(getString(R.string.settings_language_layout))
        languageButton = button("") { chooseLanguage() }
        layoutButton = button("") { chooseLayout() }
        input.addView(languageButton)
        input.addView(layoutButton)
        val typing = section(getString(R.string.settings_typing))
        typing.addView(preferenceSwitch(
            TypingPreferences.ADAPTIVE_RANKING_KEY,
            getString(R.string.settings_adaptive_word_ranking),
            true,
        ))
        typing.addView(TextView(this).apply {
            text = getString(R.string.settings_adaptive_ranking_privacy_note)
            textSize = 13f
            setTextColor(chrome.mutedText)
            setPadding(dp(8), dp(4), dp(8), dp(6))
        })
        lateinit var resetRanking: Button
        resetRanking = button(getString(R.string.settings_reset_learned_rankings)) { confirmRankingReset(resetRanking) }
        typing.addView(resetRanking)
        typing.addView(button(getString(R.string.settings_per_text_field_type_configuration)) {
            startActivity(Intent(this, FieldConfigurationActivity::class.java))
        })
        val feedback = section(getString(R.string.settings_feedback))
        feedback.addView(preferenceSwitch("key_sound", getString(R.string.settings_sound_on_keypress), false))
        feedback.addView(preferenceSwitch("key_vibration", getString(R.string.settings_vibrate_on_keypress_and_gestures), false))
        val appearance = section(getString(R.string.appearance_title))
        themeButton =
            button(getString(R.string.settings_theme_profiles_value, themes.active().name)) {
                startActivity(Intent(this, ThemeManagerActivity::class.java))
            }
        appearance.addView(themeButton)
        appearance.addView(
            button(getString(R.string.settings_keyboard_text_size)) {
                showTypographyDialog(this, prefs) {
                    preview.typography = KeyboardTypography.read(prefs, preview.theme.appearance.typography)
                }
            }
        )
        appearance.addView(TextView(this).apply {
            text = getString(R.string.settings_appearance_defaults_note)
            textSize = 12f
            setTextColor(chrome.mutedText)
            setPadding(dp(6), dp(4), dp(6), dp(4))
        })
        densityButton = button("") { chooseDensity() }
        appearance.addView(densityButton)
        heightButton = button("") {
            prefs.edit().putInt(heightPreferenceKey(), 0).remove(KeyboardHeightPolicy.LEGACY_DP_KEY).apply()
            refreshSizing()
        }
        appearance.addView(heightButton)
        appearance.addView(TextView(this).apply {
            text = getString(R.string.settings_keyboard_height_note)
            textSize = 13f
            setTextColor(chrome.mutedText)
            setPadding(dp(8), dp(4), dp(8), dp(6))
        })
        refreshSizing()
        preview =
            GestureKeyboardView(
                this,
                layouts,
                object : GestureKeyboardView.Events {
                    override fun capital() = false

                    override fun shiftMode() = com.ratskey.v2.ime.ShiftMode.OFF

                    override fun canRecognize() = false

                    override fun onBatch(batch: TouchBatch) {}

                    override fun onModifier(code: Int) {}

                    override fun onLongPress(key: PositionedKey, capital: Boolean) = false

                    override fun onFeedback(event: com.ratskey.v2.ime.FeedbackEvent) {}

                    override fun onTrackpadSelect(active: Boolean) {}

                    override fun onTrackpadEdge(horizontal: Int, vertical: Int): Boolean = false

                    override fun secondaryHint(key: PositionedKey, capital: Boolean): String? = null
                },
            )
        appearance.addView(preview, LinearLayout.LayoutParams(-1, -2))
        refreshSelection()
        setContentView(
            ScrollView(this).apply {
                isFillViewport = true
                addView(panel)
                if (android.os.Build.VERSION.SDK_INT >= 30)
                    setOnApplyWindowInsetsListener { view, insets ->
                        val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                        val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                        view.setPadding(
                            bars.left,
                            bars.top,
                            bars.right,
                            maxOf(bars.bottom, ime.bottom),
                        )
                        insets
                    }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        prefs.registerOnSharedPreferenceChangeListener(selectionListener)
        if (::preview.isInitialized) {
            refreshSelection()
            refreshTheme()
            refreshSizing()
        }
    }

    override fun onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(selectionListener)
        super.onPause()
    }

    private fun surface(color: Int, radius: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun section(title: String): LinearLayout {
        val group = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        group.addView(View(this).apply { setBackgroundColor(chrome.border) },
            LinearLayout.LayoutParams(-1, dp(1)))
        group.addView(
            TextView(this).apply {
                text = title
                textSize = 17f
                setTextColor(chrome.primaryText)
                setPadding(dp(8), dp(12), dp(8), dp(6))
                setTypeface(null, android.graphics.Typeface.BOLD)
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }
        )
        panel.addView(group, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return group
    }

    private fun button(value: String, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            minHeight = dp(48)
            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
            setTextColor(chrome.primaryText)
            setPadding(dp(12), 0, dp(12), 0)
            background =
                android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(chrome.pressedSurface),
                    surface(chrome.contentSurface, SettingsTokens.CARD_RADIUS),
                    null,
                )
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) }
            setOnClickListener { action() }
        }

    private fun preferenceSwitch(key: String, label: String, default: Boolean) =
        Switch(this).apply {
            text = label
            isChecked = prefs.getBoolean(key, default)
            setTextColor(chrome.primaryText)
            minHeight = dp(48)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(chrome.highlightText, chrome.mutedText),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(chrome.pressedSurface, chrome.controlSurface),
            )
            setPadding(dp(8), 0, dp(8), 0)
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean(key, value).apply() }
        }

    private fun confirmRankingReset(control: Button) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_reset_rankings_confirm))
            .setMessage(
                getString(R.string.settings_reset_rankings_confirm_note)
            )
            .setNegativeButton(getString(R.string.action_cancel), null)
            .setPositiveButton(getString(R.string.action_reset)) { _, _ ->
                control.isEnabled = false
                control.text = getString(R.string.settings_resetting_learned_rankings)
                AdaptiveWordStore.get(applicationContext).reset { persisted ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        control.isEnabled = true
                        control.text = if (persisted) getString(R.string.settings_reset_learned_rankings) else getString(R.string.settings_reset_failed_retry)
                        Toast.makeText(
                            this,
                            if (persisted) getString(R.string.settings_learned_rankings_reset)
                            else getString(R.string.settings_reset_rankings_failure),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                // Notify a live IME only after the store has invalidated the current generation.
                val key = TypingPreferences.ADAPTIVE_RESET_REVISION_KEY
                prefs.edit().putLong(key, prefs.getLong(key, 0L) + 1L).apply()
            }
            .show().also { SettingsChrome(this, chrome).styleDialog(it) }
    }

    private fun heightPreferenceKey() = KeyboardHeightPolicy.preferenceKey(
        resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE,
    )

    private fun refreshSizing() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        densityButton.text = getString(R.string.settings_symbol_density_value, getString(if (comfortable) R.string.density_comfortable else R.string.density_compact))
        val step = KeyboardHeightPolicy.normalize(prefs.getInt(heightPreferenceKey(), 0))
        heightButton.text = if (step > 0) getString(R.string.settings_reset_height, heightLabel(step)) else
            getString(R.string.settings_height_smallest)
        heightButton.isEnabled = step > 0
        heightButton.alpha = if (step > 0) 1f else .8f
        if (::preview.isInitialized) preview.heightStep = step
    }

    private fun chooseDensity() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.symbol_density))
            .setSingleChoiceItems(arrayOf(getString(R.string.settings_compact_more_items), getString(R.string.settings_comfortable_larger_targets)),
                if (comfortable) 1 else 0) { dialog, index ->
                prefs.edit().putString("picker_density", if (index == 1) "comfortable" else "compact").apply()
                refreshSizing()
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show().also { SettingsChrome(this, chrome).styleDialog(it) }
    }

    private fun chooseLanguage() {
        val options = layouts.languages
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.keyboard_language))
            .setSingleChoiceItems(
                options.map { it.name }.toTypedArray(),
                options.indexOfFirst { it.code == selection.current().language.code },
            ) { dialog, index ->
                selection.selectLanguage(options[index])
                refreshSelection()
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show().also { SettingsChrome(this, chrome).styleDialog(it) }
    }

    private fun chooseLayout() {
        val options = KeyboardSelection.choices.entries.toList()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.keyboard_layout))
            .setSingleChoiceItems(
                options.map { layoutLabel(it.key) }.toTypedArray(),
                options.indexOfFirst { it.key == selection.current().layout },
            ) { dialog, index ->
                selection.selectLayout(options[index].key)
                refreshSelection()
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show().also { SettingsChrome(this, chrome).styleDialog(it) }
    }

    private fun refreshSelection() {
        val state = selection.current()
        languageButton.text = getString(R.string.settings_language_value, state.language.name)
        layoutButton.text = getString(R.string.settings_layout_value, layoutLabel(state.layout))
        layoutButton.isEnabled = state.language.latin
        layoutButton.alpha = if (state.language.latin) 1f else .6f
        val (display, alpha) = layouts.names(state.language, state.layout)
        preview.showLayout(display, alpha)
        refreshTheme()
    }

    private fun refreshTheme() {
        preview.theme = themes.active().forTypingLanguage(selection.current().language.code)
        preview.typography = KeyboardTypography.read(prefs, preview.theme.appearance.typography)
        themeButton.text = getString(R.string.settings_theme_profiles_value, themes.active().name)
    }
}
