package com.ratskey.v2.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import com.ratskey.v2.data.*
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey

/** Profile library and a transactional editor: drafts never affect the active IME until saved. */
class ThemeManagerActivity : Activity() {
    private lateinit var store: ThemeStore
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private var draft: KeyboardTheme? = null
    private var baseline: KeyboardTheme? = null
    private var keyboard: GestureKeyboardView? = null
    private var sample: ThemeSampleView? = null
    private var mode = 0
    private var role = 0
    private val previewTabs = mutableListOf<Button>()

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun row() =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }

    private fun surface(color: Int, radius: Int = 12) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun text(value: String, size: Float = 16f) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xfff2f5f9.toInt())
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

    private fun action(label: String, click: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            minHeight = dp(48)
            setTextColor(Color.WHITE)
            background = surface(0xff303b4b.toInt())
            setOnClickListener { click() }
            layoutParams =
                LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        }

    private fun header(title: String, subtitle: String) {
        root.addView(text(title, 25f))
        root.addView(text(subtitle, 14f).apply { setTextColor(0xff9edbd4.toInt()) })
    }

    private fun frame() {
        root =
            column().apply {
                setPadding(dp(12), dp(10), dp(12), dp(12))
                setBackgroundColor(0xff141820.toInt())
            }
        if (android.os.Build.VERSION.SDK_INT >= 30)
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                v.setPadding(
                    dp(12) + bars.left,
                    dp(10) + bars.top,
                    dp(12) + bars.right,
                    dp(12) + bars.bottom,
                )
                insets
            }
        setContentView(root)
    }

    private fun scrollBody() {
        body = column()
        root.addView(
            ScrollView(this).apply {
                addView(body)
                isFillViewport = true
            },
            LinearLayout.LayoutParams(-1, 0, 1f),
        )
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = ThemeStore(this)
        val restored =
            state?.getString("draft")?.let { runCatching { store.decode(it) }.getOrNull() }
        if (restored != null && store.isCustom(restored.name)) {
            draft = restored
            baseline = store.original(restored.name) ?: restored
            mode = state.getInt("mode").coerceIn(0, 3)
            role = state.getInt("role").coerceIn(0, roles.lastIndex)
            renderEditor()
        } else renderLibrary()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        draft?.let { outState.putString("draft", store.encode(it)) }
        outState.putInt("mode", mode)
        outState.putInt("role", role)
    }

    private fun section(label: String) {
        body.addView(
            text(label, 18f).apply {
                setTextColor(0xff9edbd4.toInt())
                setTypeface(null, Typeface.BOLD)
            }
        )
    }

    private fun renderLibrary() {
        draft = null
        baseline = null
        keyboard = null
        sample = null
        frame()
        header("Theme profiles", "Choose a preset, or build a personal keyboard palette.")
        scrollBody()
        body.addView(action("+ Create custom profile") { duplicate(store.active(), true) })
        section("Custom profiles")
        val custom = store.profiles().filter { store.isCustom(it.name) }
        if (custom.isEmpty())
            body.addView(text("No custom profiles yet. Duplicate any preset to get started.", 14f))
        custom.forEach { profileRow(it, true) }
        section("Built-in profiles")
        store.presets.forEach { profileRow(it, false) }
        root.addView(action("Done") { finish() })
    }

    private fun profileRow(theme: KeyboardTheme, custom: Boolean) {
        val line =
            row().apply {
                background = surface(0xff232c38.toInt())
                setPadding(dp(10), dp(6), dp(10), dp(6))
            }
        val palette = row()
        listOf(theme.deck, theme.key, theme.function, theme.accent).forEach { color ->
            palette.addView(
                View(this).apply { background = surface(color, 4) },
                LinearLayout.LayoutParams(dp(17), dp(28)).apply { marginEnd = dp(2) },
            )
        }
        line.addView(palette)
        line.addView(
            text(theme.name + if (store.active().name == theme.name) "  · Active" else ""),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        line.addView(text("›", 22f))
        line.minimumHeight = dp(60)
        line.contentDescription =
            theme.name + if (store.active().name == theme.name) ", active profile" else ", profile"
        line.setOnClickListener { options(theme, custom) }
        body.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }

    private fun options(theme: KeyboardTheme, custom: Boolean) {
        val actions =
            if (custom) arrayOf("Activate", "Edit", "Rename", "Duplicate", "Delete")
            else arrayOf("Activate", "Duplicate and edit")
        AlertDialog.Builder(this)
            .setTitle(theme.name)
            .setItems(actions) { _, index ->
                when (actions[index]) {
                    "Activate" -> {
                        store.select(theme.name)
                        renderLibrary()
                    }
                    "Edit" -> edit(theme)
                    "Rename" ->
                        nameDialog("Rename profile", theme.name) {
                            store.rename(theme.name, it)
                            renderLibrary()
                        }
                    "Duplicate" -> duplicate(theme, true)
                    "Duplicate and edit" -> duplicate(theme, true)
                    "Delete" ->
                        AlertDialog.Builder(this)
                            .setTitle("Delete ${theme.name}?")
                            .setMessage("This removes only this custom profile.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                store.delete(theme.name)
                                renderLibrary()
                            }
                            .show()
                }
            }
            .show()
    }

    private fun duplicate(theme: KeyboardTheme, edit: Boolean) {
        val names = store.profiles().map { it.name.lowercase() }.toSet()
        var name = "${theme.name} custom"
        var i = 2
        while (name.lowercase() in names) {
            name = "${theme.name} custom ${i++}"
        }
        nameDialog("New custom profile", name) {
            store.duplicate(theme, it, activate = false)
            if (edit) edit(store.profiles().first { profile -> profile.name == it })
            else renderLibrary()
        }
    }

    private fun nameDialog(title: String, initial: String, apply: (String) -> Unit) {
        val input =
            EditText(this).apply {
                setSingleLine(true)
                setText(initial)
                selectAll()
            }
        val dialog =
            AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)
                .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching { apply(input.text.toString().trim()) }
                .onSuccess { dialog.dismiss() }
                .onFailure { input.error = "Enter a unique, nonempty profile name" }
        }
    }

    private fun edit(theme: KeyboardTheme) {
        draft = theme
        baseline = store.original(theme.name) ?: theme
        role = 0
        mode = 0
        renderEditor()
    }

    private val roles =
        listOf(
            "Keyboard background",
            "Letter keys",
            "Function keys",
            "Key text",
            "Accent",
            "Outline",
            "Pressed keys",
        )

    private fun value(index: Int): Int =
        draft!!.let {
            when (index) {
                0 -> it.deck
                1 -> it.key
                2 -> it.function
                3 -> it.text
                4 -> it.accent
                5 -> it.border
                else -> it.pressed
            }
        }

    private fun changeColor(index: Int, color: Int) {
        draft =
            draft!!.let {
                when (index) {
                    0 -> it.copy(deck = color)
                    1 -> it.copy(key = color)
                    2 -> it.copy(function = color)
                    3 -> it.copy(text = color)
                    4 -> it.copy(accent = color)
                    5 -> it.copy(border = color)
                    else -> it.copy(pressed = color)
                }
            }
        refreshPreview()
    }

    private fun fill(): ThemeFill =
        draft!!.let {
            when (role) {
                0 -> it.deckFill
                1 -> it.keyFill
                else -> it.functionFill
            }
        }

    private fun changeFill(fill: ThemeFill) {
        draft =
            draft!!.let {
                when (role) {
                    0 -> it.copy(deckFill = fill)
                    1 -> it.copy(keyFill = fill)
                    else -> it.copy(functionFill = fill)
                }
            }
        refreshPreview()
    }

    private fun renderEditor() {
        frame()
        header(draft!!.name, "Custom appearance · live preview")
        val tabs = row()
        previewTabs.clear()
        listOf("Keyboard", "Picker", "Search", "Punctuation").forEachIndexed { i, label ->
            tabs.addView(
                action(label) {
                        mode = i
                        showPreview()
                    }
                    .apply {
                        textSize = 12f
                        setPadding(0, 0, 0, 0)
                        previewTabs.add(this)
                    },
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(2) },
            )
        }
        root.addView(tabs)
        val layouts = LayoutRepository(this)
        keyboard =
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
                    },
                    previewHeightDp = 150,
                )
                .apply {
                    val state =
                        KeyboardSelection(
                                getSharedPreferences("keyboard_preferences", MODE_PRIVATE),
                                layouts,
                            )
                            .current()
                    val (display, alpha) = layouts.names(state.language, state.layout)
                    showLayout(display, alpha)
                    theme = draft!!
                }
        root.addView(keyboard, LinearLayout.LayoutParams(-1, dp(150)))
        sample = ThemeSampleView(this, draft!!).apply { visibility = View.GONE }
        root.addView(sample, LinearLayout.LayoutParams(-1, dp(150)))
        showPreview()
        scrollBody()
        renderControls()
        val actions = row()
        actions.addView(action("Cancel") { discard() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(
            action("Save & activate") {
                store.save(draft!!)
                renderLibrary()
            },
            LinearLayout.LayoutParams(0, dp(48), 1f),
        )
        root.addView(actions)
    }

    private fun showPreview() {
        previewTabs.forEachIndexed { i, button ->
            button.isSelected = i == mode
            button.background = surface(if (i == mode) 0xff9edbd4.toInt() else 0xff303b4b.toInt())
            button.setTextColor(if (i == mode) 0xff141820.toInt() else Color.WHITE)
        }
        keyboard?.visibility = if (mode == 0) View.VISIBLE else View.GONE
        sample?.visibility = if (mode == 0) View.GONE else View.VISIBLE
        sample?.mode = mode
        sample?.invalidate()
    }

    private fun refreshPreview() {
        keyboard?.theme = draft!!
        sample?.theme = draft!!
        sample?.invalidate()
    }

    private fun renderControls() {
        body.removeAllViews()
        body.addView(
            action("Apply palette preset ›") {
                AlertDialog.Builder(this)
                    .setTitle("Palette presets")
                    .setItems(store.presets.map { it.name }.toTypedArray()) { _, i ->
                        draft = store.presets[i].copy(name = draft!!.name)
                        refreshPreview()
                        renderControls()
                    }
                    .show()
            }
        )
        body.addView(
            action("Reset to original ›") {
                AlertDialog.Builder(this)
                    .setTitle("Reset profile colors?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Reset") { _, _ ->
                        draft = baseline
                        refreshPreview()
                        renderControls()
                    }
                    .show()
            }
        )
        section("Color roles")
        roles.forEachIndexed { i, label ->
            val line = row()
            line.addView(
                View(this).apply {
                    background = surface(value(i), 6).apply { setStroke(dp(1), 0xff64748b.toInt()) }
                },
                LinearLayout.LayoutParams(dp(34), dp(30)),
            )
            line.addView(
                action(label + if (role == i) "  · Editing" else "  ›") {
                    role = i
                    renderControls()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f),
            )
            body.addView(line)
            if (i == role) {
                body.addView(
                    action("Base color   " + String.format("#%06X", value(i) and 0xffffff)) {
                        pickThemeColor(this, label, value(i), false) {
                            changeColor(i, it)
                            renderControls()
                        }
                    }
                )
                if (i < 3) renderFill()
            }
        }
    }

    private fun renderFill() {
        val current = fill()
        body.addView(
            action(
                "Fill type · ${current.mode.name.lowercase().replaceFirstChar { it.uppercase() }}"
            ) {
                val options = FillMode.entries
                AlertDialog.Builder(this)
                    .setTitle("Fill type")
                    .setSingleChoiceItems(
                        options.map { it.name.lowercase() }.toTypedArray(),
                        current.mode.ordinal,
                    ) { dialog, i ->
                        var next = current.copy(mode = options[i])
                        if (next.mode != FillMode.SOLID && next.colors.distinct().size == 1)
                            next = next.color(0, value(role)).color(1, blendWhite(value(role)))
                        changeFill(next)
                        dialog.dismiss()
                        renderControls()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )
        if (current.mode == FillMode.SOLID) return
        if (role != 0)
            body.addView(
                action(
                    "Gradient scope · " +
                        if (current.continuous) "Across keyboard" else "Individual keys"
                ) {
                    changeFill(fill().copy(continuous = !fill().continuous))
                    renderControls()
                }
            )
        if (current.mode == FillMode.LINEAR)
            slider("Angle", 0, 359, current.angle) { changeFill(fill().copy(angle = it)) }
        else {
            slider("Center X (%)", 0, 100, current.centerX) {
                changeFill(fill().copy(centerX = it))
            }
            slider("Center Y (%)", 0, 100, current.centerY) {
                changeFill(fill().copy(centerY = it))
            }
            slider("Radius (%)", 10, 150, current.radius) { changeFill(fill().copy(radius = it)) }
        }
        section("Color stops")
        current.colors.forEachIndexed { i, color ->
            val line = row()
            line.addView(
                View(this).apply { background = surface(color, 5) },
                LinearLayout.LayoutParams(dp(32), dp(30)),
            )
            line.addView(
                action("Stop ${i+1} · ${current.positions[i]}%") {
                    pickThemeColor(this, "Gradient stop ${i+1}", fill().colors[i], true) {
                        changeFill(fill().color(i, it))
                        renderControls()
                    }
                },
                LinearLayout.LayoutParams(0, dp(48), 1f),
            )
            if (current.colors.size > 2)
                line.addView(
                    action("−") {
                            changeFill(fill().removeStop(i))
                            renderControls()
                        }
                        .apply { contentDescription = "Remove stop ${i+1}" },
                    LinearLayout.LayoutParams(dp(48), dp(48)),
                )
            body.addView(line)
            if (i in 1 until current.colors.lastIndex)
                slider(
                    "Position (%)",
                    current.positions[i - 1],
                    current.positions[i + 1],
                    current.positions[i],
                ) {
                    changeFill(fill().position(i, it))
                }
        }
        if (current.colors.size < 12)
            body.addView(
                action("+ Add color stop") {
                    changeFill(fill().addStop())
                    renderControls()
                }
            )
        body.addView(
            action("Reverse gradient") {
                changeFill(fill().reverse())
                renderControls()
            }
        )
    }

    private fun slider(label: String, min: Int, max: Int, current: Int, change: (Int) -> Unit) {
        val labelView = text("$label · $current", 14f)
        body.addView(labelView)
        body.addView(
            SeekBar(this).apply {
                contentDescription = label
                this.max = max - min
                progress = current - min
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            bar: SeekBar,
                            progress: Int,
                            fromUser: Boolean,
                        ) {
                            if (fromUser) {
                                labelView.text = "$label · ${min+progress}"
                                change(min + progress)
                            }
                        }

                        override fun onStartTrackingTouch(bar: SeekBar) {}

                        override fun onStopTrackingTouch(bar: SeekBar) {}
                    }
                )
            }
        )
    }

    private fun blendWhite(color: Int) =
        Color.rgb(
            Color.red(color) + (255 - Color.red(color)) / 3,
            Color.green(color) + (255 - Color.green(color)) / 3,
            Color.blue(color) + (255 - Color.blue(color)) / 3,
        )

    private fun discard() {
        AlertDialog.Builder(this)
            .setTitle("Discard unsaved changes?")
            .setNegativeButton("Keep editing", null)
            .setPositiveButton("Discard") { _, _ -> renderLibrary() }
            .show()
    }

    @Deprecated("Uses platform back for legacy API support")
    override fun onBackPressed() {
        if (draft != null) discard() else finish()
    }
}
