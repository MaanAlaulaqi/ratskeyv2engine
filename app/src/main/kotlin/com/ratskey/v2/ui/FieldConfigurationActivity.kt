package com.ratskey.v2.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.ratskey.v2.ime.FieldGesture
import com.ratskey.v2.ime.FormattingContext
import com.ratskey.v2.ime.FormattingOption
import com.ratskey.v2.ime.TypingPreferences

/** Live field-specific settings. Each expandable section owns only its own preferences. */
class FieldConfigurationActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private val chrome by lazy { NativeUiTokens.from(NativeUiTokens.nearBlackTheme()) }
    private val sections = mutableMapOf<FormattingContext, Section>()
    private var expanded: FormattingContext? = null
    private var syncing = false

    private data class Toggle(val key: String, val default: Boolean, val view: Switch, val compatibleOnly: Boolean)
    private data class Section(val header: Button, val body: LinearLayout, val toggles: MutableList<Toggle>)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        expanded = state?.getString("expanded")?.let { name ->
            FormattingContext.entries.firstOrNull { it.name == name }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chrome.background)
            setPadding(dp(16), dp(12), dp(16), dp(20))
        }
        root.addView(button("Back to keyboard settings") { finish() })
        root.addView(TextView(this).apply {
            text = "Per text field type configuration"
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(chrome.primaryText)
            setPadding(dp(6), dp(14), dp(6), dp(6))
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        root.addView(note("Changes apply immediately. Expand a field type to configure its formatting and gestures."))
        val options = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(options)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        FormattingContext.entries.forEach { context -> addSection(options, context) }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                view.setPadding(dp(16) + bars.left, dp(12) + bars.top,
                    dp(16) + bars.right, dp(20) + bars.bottom)
                insets
            }
        }
        setContentView(root)
        updateSections()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("expanded", expanded?.name)
        super.onSaveInstanceState(outState)
    }

    private fun addSection(parent: LinearLayout, context: FormattingContext) {
        val header = button(context.title) {
            expanded = if (expanded == context) null else context
            updateSections()
        }
        header.contentDescription = context.title
        parent.addView(header)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(12))
            setBackgroundColor(chrome.contentSurface)
        }
        parent.addView(body, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        val toggles = mutableListOf<Toggle>()
        val section = Section(header, body, toggles)
        sections[context] = section
        body.addView(note(when (context) {
            FormattingContext.NORMAL -> "Choose automatic formatting and gestures for ordinary text."
            FormattingContext.WEB -> "Choose formatting for browser searches and addresses. Website endings always attach without an extra gap."
            FormattingContext.EMAIL -> "Choose formatting for email address fields only."
            FormattingContext.PASSWORD -> "Password input stays literal. Word prediction, learning, word deletion and text trackpad access remain disabled."
            FormattingContext.RAW -> "Compatible typing keeps swipe words and contextual deletion in terminal and other unclassified editors. These editors never learn words or retain previous-word suggestions."
            FormattingContext.NUMBER, FormattingContext.PHONE -> "These fields always use literal input; choose which editing gestures to allow."
        }))
        if (context == FormattingContext.RAW) {
            addToggle(section, TypingPreferences.RAW_LITERAL_KEY, "Strict literal input", false)
            body.addView(note("Use this only if an editor cannot handle composing text. Sends characters immediately without predictions, automatic formatting or surrounding-text gestures."))
        }
        if (context.allowsFormatting) {
            body.addView(note("Automatic formatting", heading = true))
            FormattingOption.entries.forEach { option ->
                addToggle(section, option.key(context), option.label, option.default(context),
                    compatibleOnly = context == FormattingContext.RAW)
            }
        }
        body.addView(note("Gestures", heading = true))
        FieldGesture.entries.filter { it.available(context) }.forEach { gesture ->
            addToggle(section, gesture.key(context), gesture.label, gesture.default(context),
                compatibleOnly = context == FormattingContext.RAW && gesture != FieldGesture.PUNCTUATION)
        }
        body.addView(button("Reset defaults") {
            val editor = prefs.edit()
            toggles.forEach { editor.remove(it.key) }
            editor.apply()
            updateSections()
        })
    }

    private fun addToggle(section: Section, key: String, label: String, default: Boolean,
                          compatibleOnly: Boolean = false) {
        val toggle = Switch(this).apply {
            text = label
            isChecked = prefs.getBoolean(key, default)
            minHeight = dp(48)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            textSize = 15f
            setTextColor(chrome.primaryText)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(chrome.highlightText, chrome.mutedText),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(chrome.pressedSurface, chrome.controlSurface),
            )
            setOnCheckedChangeListener { _, enabled ->
                if (!syncing) {
                    prefs.edit().putBoolean(key, enabled).apply()
                    if (key == TypingPreferences.RAW_LITERAL_KEY) updateSections()
                }
            }
        }
        section.body.addView(toggle, LinearLayout.LayoutParams(-1, -2))
        section.toggles.add(Toggle(key, default, toggle, compatibleOnly))
    }

    private fun updateSections() {
        val strict = prefs.getBoolean(TypingPreferences.RAW_LITERAL_KEY, false)
        syncing = true
        try {
            sections.forEach { (context, section) ->
                val open = context == expanded
                section.header.text = context.title + if (open) "  ⌄" else "  ›"
                if (android.os.Build.VERSION.SDK_INT >= 30)
                    section.header.stateDescription = if (open) "Expanded" else "Collapsed"
                section.body.visibility = if (open) View.VISIBLE else View.GONE
                section.toggles.forEach { toggle ->
                    toggle.view.isChecked = prefs.getBoolean(toggle.key, toggle.default)
                    toggle.view.isEnabled = !toggle.compatibleOnly || !strict
                }
            }
        } finally {
            syncing = false
        }
    }

    private fun note(value: String, heading: Boolean = false) = TextView(this).apply {
        text = value
        textSize = if (heading) 15f else 14f
        setTextColor(if (heading) chrome.primaryText else chrome.mutedText)
        if (heading) setTypeface(null, Typeface.BOLD)
        setPadding(dp(6), dp(9), dp(6), dp(7))
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        minHeight = dp(48)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setTextColor(chrome.primaryText)
        textSize = 16f
        setPadding(dp(12), dp(5), dp(12), dp(5))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        background = RippleDrawable(
            ColorStateList.valueOf(chrome.pressedSurface),
            GradientDrawable().apply {
                setColor(chrome.controlSurface)
                cornerRadius = dp(NativeUiTokens.controlCornerDp).toFloat()
            }, null,
        )
        setOnClickListener { action() }
    }
}
