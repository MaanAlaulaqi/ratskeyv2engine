package com.ratskey.v2.ui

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
import com.ratskey.v2.data.AdaptiveWordStore
import com.ratskey.v2.ime.FieldGesture
import com.ratskey.v2.ime.FormattingContext
import com.ratskey.v2.ime.FormattingOption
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
    private val chrome by lazy { NativeUiTokens.from(NativeUiTokens.nearBlackTheme()) }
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
        panel.addView(heading("V2  ·  Offline two-finger typing", 15f, muted = true))
        val testing = section("Test input")
        testing.addView(
            EditText(this).apply {
                id = android.R.id.input
                hint = "Try two-finger swiping here"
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
                hint = "Dummy password test"
                setTextColor(chrome.primaryText)
                setHintTextColor(chrome.mutedText)
                backgroundTintList = ColorStateList.valueOf(chrome.border)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            },
            LinearLayout.LayoutParams(-1, -2),
        )
        val setup = section("Keyboard setup")
        setup.addView(
            button("Enable keyboard") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        )
        setup.addView(
            button("Select keyboard") {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
        )
        setup.addView(preferenceSwitch(
            KeyboardDisplayBar.SYSTEM_CONTROLS_KEY,
            "Keyboard switching and hide toolbar page",
            true,
        ))
        val input = section("Language & layout")
        languageButton = button("") { chooseLanguage() }
        layoutButton = button("") { chooseLayout() }
        input.addView(languageButton)
        input.addView(layoutButton)
        val typing = section("Typing")
        typing.addView(preferenceSwitch(
            TypingPreferences.ADAPTIVE_RANKING_KEY,
            "Adaptive word ranking",
            true,
        ))
        typing.addView(TextView(this).apply {
            text = "Learn from accepted swipe words and deliberate corrections. Preferences stay on this device, separately for each language. Private, password, address and keyboard search fields are excluded."
            textSize = 13f
            setTextColor(chrome.mutedText)
            setPadding(dp(8), dp(4), dp(8), dp(6))
        })
        lateinit var resetRanking: Button
        resetRanking = button("Reset learned rankings") { confirmRankingReset(resetRanking) }
        typing.addView(resetRanking)
        typing.addView(button("Per text field type configuration  ›") { showFieldConfiguration() })
        val feedback = section("Feedback")
        feedback.addView(preferenceSwitch("key_sound", "Sound on keypress", false))
        feedback.addView(preferenceSwitch("key_vibration", "Vibrate on keypress and gestures", false))
        val appearance = section("Appearance")
        themeButton =
            button("Theme profiles · ${themes.active().name}  ›") {
                startActivity(Intent(this, ThemeManagerActivity::class.java))
            }
        appearance.addView(themeButton)
        appearance.addView(
            button("Keyboard text size  ›") {
                showTypographyDialog(this, prefs) {
                    preview.typography = KeyboardTypography.read(prefs, preview.theme.appearance.typography)
                }
            }
        )
        appearance.addView(TextView(this).apply {
            text = "Device-wide text size and symbol density apply to profiles that inherit defaults. Edit per-profile overrides in Theme profiles."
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
            text = "Swipe upward from Backspace to cycle through small height changes. The fourth swipe resets to smallest."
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
                    surface(chrome.contentSurface, NativeUiTokens.controlCornerDp),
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
            .setTitle("Reset learned rankings?")
            .setMessage(
                "Clear learned swipe preferences for every language. Explicitly saved dictionary words, themes and typing settings will not be removed. New preferences can be learned if adaptive word ranking stays enabled."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ ->
                control.isEnabled = false
                control.text = "Resetting learned rankings…"
                AdaptiveWordStore.get(applicationContext).reset { persisted ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        control.isEnabled = true
                        control.text = if (persisted) "Reset learned rankings" else "Reset failed · Retry"
                        Toast.makeText(
                            this,
                            if (persisted) "Learned rankings reset."
                            else "Could not save the reset. Previous rankings may return after restart. Please retry.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                // Notify a live IME only after the store has invalidated the current generation.
                val key = TypingPreferences.ADAPTIVE_RESET_REVISION_KEY
                prefs.edit().putLong(key, prefs.getLong(key, 0L) + 1L).apply()
            }
            .show()
    }

    private fun showFieldConfiguration() {
        val contexts = FormattingContext.entries
        AlertDialog.Builder(this)
            .setTitle("Per text field type configuration")
            .setItems(contexts.map { it.title }.toTypedArray()) { _, item ->
                showFieldOptions(contexts[item])
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showFieldOptions(context: FormattingContext) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun note(value: String) {
            body.addView(TextView(this).apply {
                text = value
                textSize = 14f
                setPadding(0, dp(8), 0, dp(8))
            })
        }
        note(when (context) {
            FormattingContext.NORMAL -> "Choose automatic formatting and gestures for ordinary text."
            FormattingContext.WEB -> "Choose formatting for browser searches and addresses. Website endings always attach without adding an automatic gap."
            FormattingContext.EMAIL -> "Choose formatting for email address fields only."
            FormattingContext.PASSWORD -> "Password input is always literal. Suggestions, word learning, word deletion and text trackpad access remain disabled."
            FormattingContext.RAW -> "Terminal and other editors without a text input class use literal character commits and direct control keys. No word prediction, learning, surrounding text or text trackpad access."
            FormattingContext.NUMBER, FormattingContext.PHONE -> "These fields always use literal input; choose which editing shortcuts to enable."
        })
        val switches = mutableListOf<Triple<String, Boolean, Switch>>()
        fun addToggle(key: String, label: String, default: Boolean) {
            val toggle = Switch(this).apply {
                text = label
                isChecked = prefs.getBoolean(key, default)
                minHeight = dp(52)
            }
            body.addView(toggle)
            switches.add(Triple(key, default, toggle))
        }
        if (context.allowsFormatting) {
            note("Automatic formatting")
            FormattingOption.entries.forEach { option ->
                addToggle(option.key(context), option.label, option.default(context))
            }
        }
        note("Gestures")
        FieldGesture.entries.filter { it.available(context) }.forEach { gesture ->
            addToggle(gesture.key(context), gesture.label, gesture.default(context))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(context.title)
            .setView(ScrollView(this).apply { addView(body) })
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Reset defaults", null)
            .setPositiveButton("Apply") { _, _ ->
                val editor = prefs.edit()
                switches.forEach { (key, _, toggle) -> editor.putBoolean(key, toggle.isChecked) }
                editor.apply()
            }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                switches.forEach { (_, default, toggle) -> toggle.isChecked = default }
            }
        }
        dialog.show()
    }

    private fun heightPreferenceKey() = KeyboardHeightPolicy.preferenceKey(
        resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE,
    )

    private fun refreshSizing() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        densityButton.text = "Symbol density · " + (if (comfortable) "Comfortable" else "Compact") + "  ›"
        val step = KeyboardHeightPolicy.normalize(prefs.getInt(heightPreferenceKey(), 0))
        heightButton.text = if (step > 0) "Reset keyboard height · ${KeyboardHeightPolicy.label(step)}" else
            "Keyboard height · Smallest"
        heightButton.isEnabled = step > 0
        heightButton.alpha = if (step > 0) 1f else .8f
        if (::preview.isInitialized) preview.heightStep = step
    }

    private fun chooseDensity() {
        val comfortable = prefs.getString("picker_density", "compact") == "comfortable"
        AlertDialog.Builder(this)
            .setTitle("Symbol density")
            .setSingleChoiceItems(arrayOf("Compact · more items", "Comfortable · larger targets"),
                if (comfortable) 1 else 0) { dialog, index ->
                prefs.edit().putString("picker_density", if (index == 1) "comfortable" else "compact").apply()
                refreshSizing()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseLanguage() {
        val options = layouts.languages
        AlertDialog.Builder(this)
            .setTitle("Keyboard language")
            .setSingleChoiceItems(
                options.map { it.name }.toTypedArray(),
                options.indexOfFirst { it.code == selection.current().language.code },
            ) { dialog, index ->
                selection.selectLanguage(options[index])
                refreshSelection()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseLayout() {
        val options = KeyboardSelection.choices.entries.toList()
        AlertDialog.Builder(this)
            .setTitle("Keyboard layout")
            .setSingleChoiceItems(
                options.map { it.value }.toTypedArray(),
                options.indexOfFirst { it.key == selection.current().layout },
            ) { dialog, index ->
                selection.selectLayout(options[index].key)
                refreshSelection()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshSelection() {
        val state = selection.current()
        languageButton.text = "Language · ${state.language.name}  ›"
        layoutButton.text = "Layout · ${KeyboardSelection.choices[state.layout]}  ›"
        layoutButton.isEnabled = state.language.latin
        layoutButton.alpha = if (state.language.latin) 1f else .6f
        val (display, alpha) = layouts.names(state.language, state.layout)
        preview.showLayout(display, alpha)
    }

    private fun refreshTheme() {
        preview.theme = themes.active()
        preview.typography = KeyboardTypography.read(prefs, preview.theme.appearance.typography)
        themeButton.text = "Theme profiles · ${themes.active().name}  ›"
    }
}
