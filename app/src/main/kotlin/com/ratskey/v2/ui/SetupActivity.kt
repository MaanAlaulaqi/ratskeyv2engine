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
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey

class SetupActivity : Activity() {
    private lateinit var panel: LinearLayout
    private lateinit var preview: GestureKeyboardView
    private lateinit var themeButton: Button
    private lateinit var themes: ThemeStore
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        themes = ThemeStore(this)
        panel =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(24), dp(20), dp(30))
                setBackgroundColor(Color.rgb(20, 24, 32))
            }
        fun heading(value: String, size: Float = 20f) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                setPadding(0, dp(14), 0, dp(8))
            }
        panel.addView(heading("RatsKey V2 Engine", 28f))
        panel.addView(heading("Offline concurrent-finger gesture typing.", 16f))
        panel.addView(
            button("Enable keyboard") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        )
        panel.addView(
            button("Select keyboard") {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
        )
        panel.addView(heading("Test input"))
        panel.addView(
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
        panel.addView(
            EditText(this).apply {
                id = android.R.id.edit
                hint = "Dummy password test"
                setTextColor(Color.WHITE)
                setHintTextColor(Color.LTGRAY)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            },
            LinearLayout.LayoutParams(-1, -2),
        )
        panel.addView(heading("Typing preferences"))
        listOf(
                Triple("auto_correct", "Correct typed words", true),
                Triple("auto_cap", "Automatic capitalization", true),
                Triple("auto_space", "Space after punctuation", false),
                Triple("key_sound", "Sound on keypress", false),
                Triple("key_vibration", "Vibrate on keypress and gestures", false),
            )
            .forEach { (key, label, default) ->
                panel.addView(
                    Switch(this).apply {
                        text = label
                        isChecked = prefs.getBoolean(key, default)
                        setTextColor(Color.WHITE)
                        setOnCheckedChangeListener { _, value ->
                            prefs.edit().putBoolean(key, value).apply()
                        }
                    }
                )
            }
        val layoutNames = listOf("default", "qwerty", "qwertz", "dvorak")
        panel.addView(heading("Layout"))
        panel.addView(
            Spinner(this).apply {
                adapter =
                    ArrayAdapter(
                        this@SetupActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        layoutNames,
                    )
                setSelection(
                    layoutNames.indexOf(prefs.getString("layout", "default")).coerceAtLeast(0)
                )
                onItemSelectedListener =
                    object : AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(parent: AdapterView<*>?) {}

                        override fun onItemSelected(
                            parent: AdapterView<*>?,
                            view: android.view.View?,
                            position: Int,
                            id: Long,
                        ) {
                            prefs.edit().putString("layout", layoutNames[position]).apply()
                        }
                    }
            }
        )
        panel.addView(heading("Appearance"))
        themeButton = button("Theme · ${themes.active().name}") { chooseTheme() }
        panel.addView(themeButton)
        panel.addView(button("Create or edit custom theme") { editTheme() })
        panel.addView(
            button("Delete active custom theme") {
                themes.delete(themes.active().name)
                refreshTheme()
            }
        )
        preview =
            GestureKeyboardView(
                this,
                LayoutRepository(this),
                object : GestureKeyboardView.Events {
                    override fun capital() = false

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
        panel.addView(preview, LinearLayout.LayoutParams(-1, -2))
        setContentView(
            ScrollView(this).apply {
                isFillViewport = true
                addView(panel)
                if (android.os.Build.VERSION.SDK_INT >= 30)
                    setOnApplyWindowInsetsListener { view, insets ->
                        val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                        insets
                    }
            }
        )
    }

    private fun button(value: String, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            setOnClickListener { action() }
        }

    private fun chooseTheme() {
        val profiles = themes.profiles()
        AlertDialog.Builder(this)
            .setTitle("Keyboard theme")
            .setItems(profiles.map { it.name }.toTypedArray()) { _, index ->
                themes.select(profiles[index].name)
                refreshTheme()
            }
            .show()
    }

    private fun refreshTheme() {
        preview.theme = themes.active()
        themeButton.text = "Theme · ${themes.active().name}"
    }

    private fun editTheme() {
        val original = themes.active()
        val fields =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, dp(16), 0)
            }
        val name =
            EditText(this).apply {
                hint = "Profile name"
                setText(
                    if (themes.presets.any { it.name == original.name }) "${original.name} custom"
                    else original.name
                )
            }
        fields.addView(name)
        val colors =
            listOf(
                "Background" to original.deck,
                "Key fill" to original.key,
                "Function key" to original.function,
                "Text" to original.text,
                "Accent" to original.accent,
                "Border" to original.border,
                "Gradient end" to original.gradientEnd,
            )
        val inputs =
            colors.map { (label, color) ->
                fields.addView(TextView(this).apply { text = label })
                EditText(this).apply {
                    setText(String.format("#%06X", color and 0xffffff))
                    setSingleLine(true)
                    fields.addView(this)
                }
            }
        val gradients = listOf("Solid", "Vertical", "Horizontal")
        val gradient =
            Spinner(this).apply {
                adapter =
                    ArrayAdapter(
                        this@SetupActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        gradients,
                    )
                setSelection(gradients.indexOf(original.gradient).coerceAtLeast(0))
                fields.addView(this)
            }
        val dialog =
            AlertDialog.Builder(this)
                .setTitle("Custom theme")
                .setView(ScrollView(this).apply { addView(fields) })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching {
                        val c = inputs.map { Color.parseColor(it.text.toString()) }
                        themes.save(
                            KeyboardTheme(
                                name.text.toString().trim(),
                                c[0],
                                c[1],
                                c[2],
                                c[3],
                                c[4],
                                c[5],
                                c[6],
                                gradient.selectedItem.toString(),
                            )
                        )
                    }
                    .onSuccess {
                        refreshTheme()
                        dialog.dismiss()
                    }
                    .onFailure {
                        Toast.makeText(
                                this,
                                "Use a unique profile name and valid hex colors.",
                                Toast.LENGTH_LONG,
                            )
                            .show()
                    }
            }
        }
        dialog.show()
    }
}
