package com.ratskey.v2.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.ime.FormattingContext
import com.ratskey.v2.ime.FormattingOption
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
    private val selectionListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (KeyboardSelection.isSelectionPreference(key) && ::preview.isInitialized)
                preview.post { refreshSelection() }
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
                setBackgroundColor(Color.rgb(20, 24, 32))
            }
        fun heading(value: String, size: Float = 20f) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                setPadding(0, dp(4), 0, dp(4))
            }
        panel.addView(heading("RatsKey", 30f))
        panel.addView(heading("V2  ·  Offline two-finger typing", 15f))
        val testing = section("Test input")
        testing.addView(
            EditText(this).apply {
                id = android.R.id.input
                hint = "Try two-finger swiping here"
                setTextColor(Color.WHITE)
                setHintTextColor(Color.LTGRAY)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 2
            },
            LinearLayout.LayoutParams(-1, -2),
        )
        testing.addView(
            EditText(this).apply {
                id = android.R.id.edit
                hint = "Dummy password test"
                setTextColor(Color.WHITE)
                setHintTextColor(Color.LTGRAY)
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
        val input = section("Language & layout")
        languageButton = button("") { chooseLanguage() }
        layoutButton = button("") { chooseLayout() }
        input.addView(languageButton)
        input.addView(layoutButton)
        val typing = section("Typing")
        FormattingOption.entries.forEach { option ->
            typing.addView(preferenceSwitch(
                option.key(FormattingContext.NORMAL),
                option.label,
                option.default(FormattingContext.NORMAL),
            ))
        }
        typing.addView(button("Web address fields  ›") { showAddressFormatting(FormattingContext.WEB) })
        typing.addView(button("Email address fields  ›") { showAddressFormatting(FormattingContext.EMAIL) })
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
                    preview.typography = KeyboardTypography.read(prefs)
                }
            }
        )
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
        val card =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(12))
                background = surface(Color.rgb(32, 39, 50), 16)
            }
        card.addView(
            TextView(this).apply {
                text = title
                textSize = 18f
                setTextColor(0xff9edbd4.toInt())
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
        )
        panel.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        return card
    }

    private fun button(value: String, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            minHeight = dp(48)
            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
            setTextColor(Color.WHITE)
            setPadding(dp(14), 0, dp(14), 0)
            background =
                android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33ffffff),
                    surface(Color.rgb(48, 59, 73), 10),
                    null,
                )
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            setOnClickListener { action() }
        }

    private fun preferenceSwitch(key: String, label: String, default: Boolean) =
        Switch(this).apply {
            text = label
            isChecked = prefs.getBoolean(key, default)
            setTextColor(Color.WHITE)
            minHeight = dp(52)
            setPadding(dp(8), 0, dp(8), 0)
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean(key, value).apply() }
        }

    private fun showAddressFormatting(context: FormattingContext) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        body.addView(TextView(this).apply {
            text = if (context == FormattingContext.WEB)
                "Turn on spacing for browser searches while keeping URL punctuation literal, if you prefer."
            else "Choose which automatic formatting features to allow when typing email addresses."
            textSize = 15f
            setPadding(0, 0, 0, dp(10))
        })
        val switches = FormattingOption.entries.associateWith { option ->
            Switch(this).apply {
                text = option.label
                isChecked = prefs.getBoolean(option.key(context), option.default(context))
                minHeight = dp(52)
            }.also { body.addView(it) }
        }
        body.addView(TextView(this).apply {
            text = "Password fields always stay literal. Website domain shortcuts never add an automatic space."
            textSize = 13f
            setPadding(0, dp(12), 0, 0)
        })
        val dialog = AlertDialog.Builder(this)
            .setTitle(context.title)
            .setView(ScrollView(this).apply { addView(body) })
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Reset defaults", null)
            .setPositiveButton("Apply") { _, _ ->
                val editor = prefs.edit()
                switches.forEach { (option, toggle) -> editor.putBoolean(option.key(context), toggle.isChecked) }
                editor.apply()
            }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                switches.forEach { (option, toggle) -> toggle.isChecked = option.default(context) }
            }
        }
        dialog.show()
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
        preview.typography = KeyboardTypography.read(prefs)
        themeButton.text = "Theme profiles · ${themes.active().name}  ›"
    }
}
