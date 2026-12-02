package com.ratskey.v2.ui.settings.fieldconfiguration

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import com.ratskey.v2.R
import com.ratskey.v2.ime.FieldGesture
import com.ratskey.v2.ime.FormattingContext
import com.ratskey.v2.ime.FormattingOption
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.ui.fieldTitle
import com.ratskey.v2.ui.formattingLabel
import com.ratskey.v2.ui.gestureLabel
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

/** Feature owns the selected text field and its live controls; editor policies remain in ime/. */
open class FieldConfigurationPage : Activity() {
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private val chrome by lazy { SettingsChrome(this) }
    private var selected = FormattingContext.NORMAL
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var chipScroll: HorizontalScrollView
    private val chips = mutableMapOf<FormattingContext, Button>()
    private val toggles = mutableListOf<Toggle>()
    private var syncing = false

    private data class Toggle(val key: String, val default: Boolean, val view: Switch, val compatibleOnly: Boolean)

    override fun onCreate(state: Bundle?) {
        SettingsChrome.applyActivityTheme(this)
        super.onCreate(state)
        SettingsChrome.applySystemBars(this)
        selected = state?.getString("field")?.let { value ->
            FormattingContext.entries.firstOrNull { it.name == value }
        } ?: FormattingContext.NORMAL
        val root = chrome.column().apply {
            setBackgroundColor(chrome.tokens.background)
            setPadding(chrome.dp(12), chrome.dp(8), chrome.dp(12), chrome.dp(12))
        }
        root.addView(chrome.appBar(getString(R.string.field_per_text_field_type_configuration),
            getString(R.string.field_back_to_keyboard_settings)) { finish() })
        root.addView(chrome.text(getString(R.string.field_immediate_changes_note), 13f, muted = true))
        val selector = chrome.row()
        chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(selector)
        }
        FormattingContext.entries.forEach { field ->
            val chip = chrome.button(shortTitle(field), field == selected) { changeField(field) }.apply {
                contentDescription = fieldTitle(field)
                textSize = 14f
                gravity = android.view.Gravity.CENTER
                maxLines = 1
            }
            chips[field] = chip
            selector.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = chrome.dp(6) })
        }
        root.addView(chipScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.dp(8) })
        body = chrome.column()
        scroll = ScrollView(this).apply { isFillViewport = true; addView(body) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        if (android.os.Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                android.view.WindowInsets.Type.displayCutout())
            view.setPadding(chrome.dp(12) + bars.left, chrome.dp(8) + bars.top,
                chrome.dp(12) + bars.right, chrome.dp(12) + bars.bottom)
            insets
        }
        setContentView(root)
        renderField()
        chrome.styleTree(root)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("field", selected.name)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) syncToggles()
    }

    private fun changeField(field: FormattingContext) {
        if (field == selected) return
        selected = field
        renderField()
        scroll.scrollTo(0, 0)
    }

    private fun shortTitle(field: FormattingContext): String = getString(when (field) {
        FormattingContext.NORMAL -> R.string.field_chip_normal
        FormattingContext.WEB -> R.string.field_chip_web
        FormattingContext.EMAIL -> R.string.field_chip_email
        FormattingContext.PASSWORD -> R.string.field_chip_password
        FormattingContext.RAW -> R.string.field_chip_terminal
        FormattingContext.NUMBER -> R.string.field_chip_number
        FormattingContext.PHONE -> R.string.field_chip_phone
    })

    private fun renderField() {
        chips.forEach { (field, chip) ->
            val active = selected == field
            chip.isSelected = active
            chip.background = chrome.ripple(if (active) chrome.tokens.selectedSurface else chrome.tokens.contentSurface,
                stroke = if (active) chrome.tokens.highlightText else null)
            chip.setTextColor(if (active) chrome.tokens.highlightText else chrome.tokens.primaryText)
        }
        chips[selected]?.let { chip -> chipScroll.post {
            // Keep the active selector in view, including RTL and restored state.
            val rect = android.graphics.Rect(0, 0, chip.width, chip.height)
            chip.requestRectangleOnScreen(rect, false)
        } }
        body.removeAllViews()
        toggles.clear()
        body.addView(chrome.heading(fieldTitle(selected), 21f))
        body.addView(chrome.text(getString(when (selected) {
            FormattingContext.NORMAL -> R.string.field_normal_note
            FormattingContext.WEB -> R.string.field_web_note
            FormattingContext.EMAIL -> R.string.field_email_note
            FormattingContext.PASSWORD -> R.string.field_password_note
            FormattingContext.RAW -> R.string.field_terminal_note
            FormattingContext.NUMBER, FormattingContext.PHONE -> R.string.field_literal_note
        }), 14f, muted = true))
        if (selected == FormattingContext.RAW) {
            val card = chrome.card(body)
            addToggle(card, TypingPreferences.RAW_LITERAL_KEY, getString(R.string.field_strict_literal_input), false,
                R.string.field_strict_literal_note)
        }
        if (selected.allowsFormatting) {
            val card = chrome.card(body, getString(R.string.field_automatic_formatting))
            FormattingOption.entries.forEach { option ->
                addToggle(card, option.key(selected), formattingLabel(option), option.default(selected), formattingHelp(option),
                    compatibleOnly = selected == FormattingContext.RAW)
            }
        }
        val gestures = chrome.card(body, getString(R.string.field_gestures))
        FieldGesture.entries.filter { it.available(selected) }.forEach { gesture ->
            addToggle(gestures, gesture.key(selected), gestureLabel(gesture), gesture.default(selected), gestureHelp(gesture),
                compatibleOnly = selected == FormattingContext.RAW && gesture != FieldGesture.PUNCTUATION)
        }
        body.addView(chrome.button(getString(R.string.action_reset_defaults)) {
            val editor = prefs.edit()
            toggles.forEach { editor.remove(it.key) }
            editor.apply()
            syncToggles()
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = chrome.dp(4) })
        syncToggles()
    }

    private fun formattingHelp(option: FormattingOption) = when (option) {
        FormattingOption.CORRECTION -> R.string.field_help_correction
        FormattingOption.CAPITALIZATION -> R.string.field_help_capitalization
        FormattingOption.SWIPE_SPACE -> R.string.field_help_swipe_space
        FormattingOption.PUNCTUATION_SPACE -> R.string.field_help_punctuation_space
        FormattingOption.DOUBLE_SPACE -> R.string.field_help_double_space
    }

    private fun gestureHelp(gesture: FieldGesture) = when (gesture) {
        FieldGesture.PUNCTUATION -> R.string.field_help_punctuation
        FieldGesture.WORD_DELETE -> R.string.field_help_word_delete
        FieldGesture.TRACKPAD -> R.string.field_help_trackpad
        FieldGesture.DOMAIN_PICKER -> R.string.field_help_domain
    }

    private fun addToggle(card: LinearLayout, key: String, label: String, default: Boolean, help: Int,
                          compatibleOnly: Boolean = false) {
        val toggle = chrome.toggle(label, prefs.getBoolean(key, default)) { enabled ->
            if (!syncing) {
                prefs.edit().putBoolean(key, enabled).apply()
                if (key == TypingPreferences.RAW_LITERAL_KEY) syncToggles()
            }
        }
        toggles.add(Toggle(key, default, toggle, compatibleOnly))
        val subtitle = getString(help)
        toggle.contentDescription = "$label. $subtitle"
        chrome.addRow(card, chrome.column().apply {
            addView(toggle, LinearLayout.LayoutParams(-1, -2))
            addView(chrome.text(subtitle, 12f, muted = true).apply {
                setPaddingRelative(chrome.dp(14), 0, chrome.dp(14), chrome.dp(9))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1, -2))
        })
    }

    private fun syncToggles() {
        val strict = prefs.getBoolean(TypingPreferences.RAW_LITERAL_KEY, false)
        syncing = true
        try {
            toggles.forEach { toggle ->
                toggle.view.isChecked = prefs.getBoolean(toggle.key, toggle.default)
                toggle.view.isEnabled = !toggle.compatibleOnly || !strict
            }
        } finally { syncing = false }
    }
}
