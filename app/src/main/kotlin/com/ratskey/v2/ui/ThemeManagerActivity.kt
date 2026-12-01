package com.ratskey.v2.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import com.ratskey.v2.data.*
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import kotlin.math.roundToInt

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
    private var controlGroup = 0
    private var finger = 0
    private var newDraft = false
    private var beforeRandomize: KeyboardTheme? = null
    private var rollCount = 0
    private val lockedCategories = linkedSetOf<AppearanceCategory>()
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private val fonts by lazy { FontRepository(this) }
    private val groupTitles = listOf("Colors", "Fonts", "Keys", "Trails", "Density", "Randomize")
    private val randomizeGroup = groupTitles.lastIndex
    private val previewTabs = mutableListOf<Button>()
    // Application chrome stays coherent independently of the draft/active keyboard colors.
    private val chrome by lazy { NativeUiTokens.from(NativeUiTokens.nearBlackTheme()) }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun row() =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }

    private fun surface(color: Int, radius: Int = NativeUiTokens.controlCornerDp) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun text(value: String, size: Float = 16f) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(chrome.primaryText)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

    private fun action(label: String, click: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            minHeight = dp(48)
            setTextColor(chrome.primaryText)
            background = controlSurface(false)
            elevation = 0f
            stateListAnimator = null
            setOnClickListener { click() }
            layoutParams =
                LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        }

    private fun controlSurface(selected: Boolean): RippleDrawable {
        val shape = surface(if (selected) chrome.selectedSurface else chrome.contentSurface)
        if (selected) shape.setStroke(dp(1), chrome.highlightText)
        return RippleDrawable(ColorStateList.valueOf(chrome.pressedSurface), shape, null)
    }

    private fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(
            InsetDrawable(surface(chrome.contentSurface), dp(16), dp(8), dp(16), dp(8))
        )
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
            .forEach { dialog.getButton(it)?.setTextColor(chrome.highlightText) }
    }

    private fun header(title: String, subtitle: String) {
        root.addView(text(title, 25f))
        root.addView(text(subtitle, 14f).apply { setTextColor(chrome.mutedText) })
    }

    private fun frame(scrollAll: Boolean = false) {
        root =
            column().apply {
                setPadding(dp(12), dp(10), dp(12), dp(12))
                setBackgroundColor(chrome.background)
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
        if (scrollAll) {
            setContentView(ScrollView(this).apply {
                isFillViewport = true
                addView(root, android.widget.FrameLayout.LayoutParams(-1, -2))
            })
        } else setContentView(root)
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
        if (restored != null && (store.isCustom(restored.name) || state?.getBoolean("newDraft") == true)) {
            draft = restored
            newDraft = state?.getBoolean("newDraft") == true
            baseline = state?.getString("baseline")?.let { runCatching { store.decode(it) }.getOrNull() }
                ?: store.original(restored.name) ?: restored
            controlGroup = (state?.getInt("controlGroup") ?: 0).coerceIn(0, groupTitles.lastIndex)
            finger = (state?.getInt("finger") ?: 0).coerceIn(0, 1)
            mode = (state?.getInt("mode") ?: 0).coerceIn(0, 3)
            role = (state?.getInt("role") ?: 0).coerceIn(0, roles.lastIndex)
            beforeRandomize = state?.getString("beforeRandomize")?.let { runCatching { store.decode(it) }.getOrNull() }
            rollCount = state?.getInt("rollCount") ?: 0
            val savedLocks = state?.getStringArrayList("randomizeLocks").orEmpty()
            lockedCategories.addAll(AppearanceCategory.entries.filter { it.name in savedLocks })
            renderEditor()
        } else renderLibrary()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        draft?.let { outState.putString("draft", store.encode(it)) }
        baseline?.let { outState.putString("baseline", store.encode(it)) }
        outState.putBoolean("newDraft", newDraft)
        outState.putInt("controlGroup", controlGroup)
        outState.putInt("finger", finger)
        outState.putInt("mode", mode)
        outState.putInt("role", role)
        beforeRandomize?.let { outState.putString("beforeRandomize", store.encode(it)) }
        outState.putInt("rollCount", rollCount)
        outState.putStringArrayList("randomizeLocks", ArrayList(lockedCategories.map { it.name }))
    }

    private fun section(label: String) {
        body.addView(View(this).apply { setBackgroundColor(chrome.border) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(6) })
        body.addView(
            text(label, 18f).apply {
                setTextColor(chrome.primaryText)
                setTypeface(null, Typeface.BOLD)
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }
        )
    }

    private fun renderLibrary() {
        draft = null
        baseline = null
        newDraft = false
        resetRandomizeState()
        keyboard = null
        sample = null
        frame()
        header("Theme profiles", "Choose a preset, or build a personal keyboard palette.")
        scrollBody()
        body.addView(action("+ Create custom profile") { duplicate(store.active(), true) })
        body.addView(action("Randomize appearance") { quickRandomize() })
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
                background = controlSurface(false)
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
        line.isFocusable = true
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
                            .show().also(::styleDialog)
                }
            }
            .show().also(::styleDialog)
    }

    private fun duplicate(theme: KeyboardTheme, edit: Boolean) {
        val names = store.profiles().map { it.name.lowercase() }.toSet()
        var name = "${theme.name} custom"
        var i = 2
        while (name.lowercase() in names) {
            name = "${theme.name} custom ${i++}"
        }
        nameDialog("New custom profile", name) {
            require(it.isNotBlank() && store.profiles().none { profile -> profile.name.equals(it, true) })
            if (edit) {
                val copy = theme.copy(name = it)
                edit(copy, isNew = true)
            } else {
                store.duplicate(theme, it, activate = false)
                renderLibrary()
            }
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
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching { apply(input.text.toString().trim()) }
                .onSuccess { dialog.dismiss() }
                .onFailure { input.error = "Enter a unique, nonempty profile name" }
        }
    }

    private fun edit(theme: KeyboardTheme, isNew: Boolean = false) {
        resetRandomizeState()
        draft = theme
        newDraft = isNew
        baseline = if (isNew) theme else store.original(theme.name) ?: theme
        controlGroup = 0
        finger = 0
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
        // Keep the preview pinned for ordinary portrait use. Short or enlarged layouts
        // instead scroll the entire editor so the controls and actions never disappear.
        val configuration = resources.configuration
        val scrollAll = configuration.screenHeightDp < 560 || configuration.fontScale > 1.2f
        val rowHeight = if (scrollAll) -2 else dp(48)
        frame(scrollAll)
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
                LinearLayout.LayoutParams(0, rowHeight, 1f).apply { marginEnd = dp(2) },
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
                    typography = KeyboardTypography.read(prefs, draft!!.appearance.typography)
                }
        root.addView(keyboard, LinearLayout.LayoutParams(-1, dp(150)))
        sample = ThemeSampleView(this, draft!!).apply { visibility = View.GONE }
        root.addView(sample, LinearLayout.LayoutParams(-1, dp(150)))
        showPreview()
        val groups = row()
        val groupScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(groups)
        }
        groupTitles.forEachIndexed { index, name ->
            groups.addView(action(name) {
                controlGroup = index
                for (i in 0 until groups.childCount) {
                    val button = groups.getChildAt(i) as Button
                    button.isSelected = controlGroup == i
                    button.background = controlSurface(controlGroup == i)
                    button.setTextColor(if (controlGroup == i) chrome.selectedText else chrome.primaryText)
                }
                if (controlGroup in 1..3 || controlGroup == randomizeGroup) mode = 0
                if (controlGroup == 4) mode = 1
                showPreview()
                renderControls()
            }.apply {
                isSelected = controlGroup == index
                background = controlSurface(controlGroup == index)
                setTextColor(if (controlGroup == index) chrome.selectedText else chrome.primaryText)
            }, LinearLayout.LayoutParams(-2, rowHeight))
        }
        root.addView(groupScroll)
        // The quick-randomize entry and restored drafts land directly on their selected tab.
        groupScroll.post {
            val selected = groups.getChildAt(controlGroup)
            if (selected != null) groupScroll.smoothScrollTo(selected.left, 0)
        }
        if (scrollAll) {
            body = column()
            root.addView(body, LinearLayout.LayoutParams(-1, -2))
        } else scrollBody()
        renderControls()
        val actions = row()
        actions.addView(action("Cancel") { discard() }, LinearLayout.LayoutParams(0, rowHeight, 1f))
        actions.addView(action("Save") { saveDraft(false) },
            LinearLayout.LayoutParams(0, rowHeight, 1f))
        actions.addView(
            action("Save & activate") { saveDraft(true) },
            LinearLayout.LayoutParams(0, rowHeight, 1.6f),
        )
        root.addView(actions)
    }

    private fun showPreview() {
        previewTabs.forEachIndexed { i, button ->
            button.isSelected = i == mode
            button.background = controlSurface(i == mode)
            button.setTextColor(if (i == mode) chrome.selectedText else chrome.primaryText)
        }
        keyboard?.setTrailPreviewEnabled(mode == 0 && (controlGroup == 3 || controlGroup == randomizeGroup))
        keyboard?.visibility = if (mode == 0) View.VISIBLE else View.GONE
        sample?.visibility = if (mode == 0) View.GONE else View.VISIBLE
        sample?.mode = mode
        sample?.invalidate()
    }

    private fun refreshPreview() {
        keyboard?.theme = draft!!
        keyboard?.typography = KeyboardTypography.read(prefs, draft!!.appearance.typography)
        sample?.theme = draft!!
        sample?.invalidate()
    }

    private fun renderControls() {
        body.removeAllViews()
        when (controlGroup) {
            1 -> { renderFonts(); return }
            2 -> { renderKeys(); return }
            3 -> { renderTrails(); return }
            4 -> { renderDensity(); return }
            randomizeGroup -> { renderRandomize(); return }
        }
        body.addView(
            action("Apply palette preset ›") {
                AlertDialog.Builder(this)
                    .setTitle("Palette presets")
                    .setItems(store.presets.map { it.name }.toTypedArray()) { _, i ->
                        draft = store.presets[i].copy(name = draft!!.name, appearance = draft!!.appearance)
                        refreshPreview()
                        renderControls()
                    }
                    .show().also(::styleDialog)
            }
        )
        body.addView(
            action("Reset to original ›") {
                AlertDialog.Builder(this)
                    .setTitle("Reset profile appearance?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Reset") { _, _ ->
                        draft = baseline
                        refreshPreview()
                        renderControls()
                    }
                    .show().also(::styleDialog)
            }
        )
        section("Color roles")
        roles.forEachIndexed { i, label ->
            val line = row()
            line.addView(
                View(this).apply {
                    background = surface(value(i), 6).apply { setStroke(dp(1), chrome.mutedText) }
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

    private fun resetRandomizeState() {
        beforeRandomize = null
        rollCount = 0
        lockedCategories.clear()
    }

    private fun uniqueName(base: String): String {
        val names = store.profiles().map { it.name.lowercase() }.toSet()
        var candidate = base
        var suffix = 2
        while (candidate.lowercase() in names) candidate = "$base ${suffix++}"
        return candidate
    }

    private fun quickRandomize() {
        val source = store.active()
        val original = source.copy(name = uniqueName("${source.name} random"))
        resetRandomizeState()
        newDraft = true
        baseline = original
        draft = original
        role = 0
        finger = 0
        mode = 0
        controlGroup = randomizeGroup
        rollRandomize()
        renderEditor()
    }

    private fun rollRandomize() {
        val current = draft ?: return
        if (lockedCategories.size == AppearanceCategory.entries.size) return
        beforeRandomize = current
        draft = AppearanceRandomizer.randomize(current, lockedCategories.toSet())
        rollCount++
    }

    private fun saveAsNew() {
        val current = draft ?: return
        val proposed = if (newDraft) current.name else uniqueName("${current.name} custom")
        nameDialog("Save as new profile", proposed) { name ->
            require(name.isNotBlank() && store.profiles().none { it.name.equals(name, true) })
            store.duplicate(baseline ?: current, name, activate = false)
            store.save(current.copy(name = name), activate = false)
            renderLibrary()
        }
    }

    private fun renderRandomize() {
        section("Randomized appearance")
        body.addView(text("Try combinations without changing your saved profile. Locked categories stay unchanged when you reroll.", 14f))
        val status = when {
            beforeRandomize != null -> "Randomized preview · $rollCount"
            rollCount > 0 -> "Previous preview restored"
            else -> "Ready to randomize"
        }
        body.addView(text(status, 15f).apply {
            if (android.os.Build.VERSION.SDK_INT >= 19)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
        val actions = row()
        val reroll = action(if (rollCount > 0) "Reroll" else "Randomize preview") {
            rollRandomize()
            mode = 0
            refreshPreview()
            showPreview()
            renderControls()
        }.apply { isEnabled = lockedCategories.size != AppearanceCategory.entries.size }
        actions.addView(reroll, LinearLayout.LayoutParams(0, -2, 1.5f))
        actions.addView(action("Undo") {
            val prior = beforeRandomize ?: return@action
            draft = prior
            beforeRandomize = null
            refreshPreview()
            showPreview()
            renderControls()
        }.apply { isEnabled = beforeRandomize != null }, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(actions)
        section("Category locks")
        val labels = mapOf(
            AppearanceCategory.COLORS to "Lock colors",
            AppearanceCategory.FONTS to "Lock fonts & typography",
            AppearanceCategory.KEYS to "Lock keys",
            AppearanceCategory.TRAILS to "Lock trails",
            AppearanceCategory.DENSITY to "Lock density",
        )
        AppearanceCategory.entries.forEach { category ->
            body.addView(CheckBox(this).apply {
                text = labels.getValue(category)
                setTextColor(chrome.primaryText)
                buttonTintList = ColorStateList.valueOf(chrome.highlightText)
                minHeight = dp(48)
                isChecked = category in lockedCategories
                setOnCheckedChangeListener { _, checked ->
                    if (checked) lockedCategories.add(category) else lockedCategories.remove(category)
                    reroll.isEnabled = lockedCategories.size != AppearanceCategory.entries.size
                }
            })
        }
        body.addView(action("Save as new") { saveAsNew() })
    }

    private fun saveDraft(activate: Boolean) {
        val current = draft ?: return
        if (newDraft) {
            if (store.profiles().any { it.name.equals(current.name, true) }) {
                Toast.makeText(this, "That profile name is already in use", Toast.LENGTH_SHORT).show()
                return
            }
            // Retain the untouched origin for Reset; neither write occurs before explicit Save.
            store.duplicate(baseline ?: current, current.name, activate = false)
        }
        store.save(current, activate)
        renderLibrary()
    }

    private fun editAppearance(change: (AppearanceProfile) -> AppearanceProfile) {
        val current = draft ?: return
        draft = current.copy(appearance = change(current.appearance).normalized())
        refreshPreview()
    }

    private fun <T> choose(title: String, items: List<T>, label: (T) -> String, selected: T, onSelect: (T) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(items.map(label).toTypedArray(), items.indexOf(selected)) { dialog, index ->
                onSelect(items[index])
                dialog.dismiss()
                renderControls()
            }
            .setNegativeButton("Cancel", null).show().also(::styleDialog)
    }

    private fun fontControl(title: String, choice: FontChoice, update: (FontChoice) -> Unit) {
        section(title)
        val face = fonts.resolve(choice)
        val specimen = if (FontCatalog.find(choice.id)?.supportsArabic == true) "سلام · Aa · 123" else "Aa · typewriter · 123"
        body.addView(text(specimen, 24f).apply { typeface = face })
        body.addView(action("${FontCatalog.label(choice.id)}  ›") {
            val ids = FontCatalog.ids
            // List adapter creates only a small window of sample views rather than loading the full catalog.
            val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, ids) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                    val item = super.getView(position, convertView, parent) as TextView
                    val id = getItem(position) ?: FontChoice.SYSTEM
                    val specimen = if (FontCatalog.find(id)?.supportsArabic == true) "سلام · Aa 123" else "Aa 123"
                    item.text = "${FontCatalog.label(id)} · $specimen"
                    item.typeface = fonts.resolve(FontChoice(id, 400))
                    item.setTextColor(chrome.primaryText)
                    return item
                }
            }
            AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(adapter, ids.indexOf(choice.id)) { dialog, index ->
                    val id = ids[index]
                    val weight = FontCatalog.find(id)?.supportedWeight(choice.weight) ?: choice.weight
                    update(FontChoice(id, weight))
                    dialog.dismiss()
                    renderControls()
                }
                .setNegativeButton("Cancel", null).show().also(::styleDialog)
        })
        val entry = FontCatalog.find(choice.id)
        val min = entry?.minWeight ?: 100
        val max = entry?.maxWeight ?: 900
        if (min == max) body.addView(text("Regular · $min (fixed face)", 13f))
        else slider("Weight", min, max, choice.weight.coerceIn(min, max)) { update(choice.copy(weight = it)) }
    }

    private fun renderFonts() {
        val appearance = draft!!.appearance
        fontControl("Key label font", appearance.keyFont) { choice ->
            editAppearance { it.copy(keyFont = choice) }
        }
        fontControl("Candidate and toolbar font", appearance.candidateFont) { choice ->
            editAppearance { it.copy(candidateFont = choice) }
        }
        renderTextGlow()
        section("Typography size")
        val inherited = appearance.typography == null
        body.addView(action(if (inherited) "Device default sizes · Override for this profile" else "Profile sizes · Use device defaults") {
            val t = KeyboardTypography.read(prefs)
            editAppearance { it.copy(typography = if (inherited) ProfileTypography(t.keySp, t.hintSp, t.candidateSp, t.toolbarSp) else null) }
            renderControls()
        })
        if (inherited) {
            body.addView(text("This profile follows device-wide typography settings.", 14f))
            return
        }
        val typography = appearance.typography!!
        fun change(block: (ProfileTypography) -> ProfileTypography) {
            editAppearance { it.copy(typography = block(it.typography ?: typography)) }
        }
        slider("Key labels (sp)", 14, 64, typography.keySp) { v -> change { it.copy(keySp = v) } }
        slider("Hints (sp)", 9, 16, typography.hintSp) { v -> change { it.copy(hintSp = v) } }
        slider("Candidates (sp)", 14, 24, typography.candidateSp) { v -> change { it.copy(candidateSp = v) } }
        slider("Toolbar (sp)", 12, 19, typography.toolbarSp) { v -> change { it.copy(toolbarSp = v) } }
    }

    private fun renderTextGlow() {
        section("Text glow")
        body.addView(text("A soft, colored halo around text. Enable each surface independently.", 14f))
        val glow = draft!!.appearance.textGlow
        fun update(change: (com.ratskey.v2.data.TextGlow) -> com.ratskey.v2.data.TextGlow) =
            editAppearance { it.copy(textGlow = change(it.textGlow)) }

        fun toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
            body.addView(Switch(this).apply {
                text = label
                setTextColor(chrome.primaryText)
                isChecked = value
                setOnCheckedChangeListener { _, checked -> change(checked) }
            })
        }
        toggle("Glow on key labels", glow.keys) { update { g -> g.copy(keys = it) } }
        toggle("Glow on secondary hints", glow.hints) { update { g -> g.copy(hints = it) } }
        toggle("Glow on candidates & toolbar", glow.candidates) { update { g -> g.copy(candidates = it) } }
        body.addView(action("Glow color · " + String.format("#%08X", glow.color)) {
            pickThemeColor(this, "Glow color", draft!!.appearance.textGlow.color, true) { color ->
                update { it.copy(color = color) }
                renderControls()
            }
        })
        slider("Glow radius (dp ×10)", 0, 60, (glow.radiusDp * 10).roundToInt()) { v ->
            update { it.copy(radiusDp = v / 10f) }
        }
        slider("Glow intensity (%)", 0, 100, glow.intensity) { v -> update { it.copy(intensity = v) } }
    }

    private fun renderKeys() {
        section("Key visuals")
        body.addView(text("These change the painted key only; the touch targets stay the same.", 14f))
        val keys = draft!!.appearance.keys
        slider("Corner radius (dp ×10)", 0, 180, (keys.radiusDp * 10).roundToInt()) { v ->
            editAppearance { it.copy(keys = it.keys.copy(radiusDp = v / 10f)) }
        }
        slider("Key gap (dp ×10)", 0, 50, (keys.gapDp * 10).roundToInt()) { v ->
            editAppearance { it.copy(keys = it.keys.copy(gapDp = v / 10f)) }
        }
        slider("Outline width (dp ×10)", 0, 30, (keys.borderDp * 10).roundToInt()) { v ->
            editAppearance { it.copy(keys = it.keys.copy(borderDp = v / 10f)) }
        }
    }

    private fun currentTrail(): TrailSettings = draft!!.appearance.trail(finger)

    private fun editTrail(change: (TrailSettings) -> TrailSettings) {
        editAppearance {
            if (finger == 0) it.copy(firstTrail = change(it.firstTrail)) else it.copy(secondTrail = change(it.secondTrail))
        }
    }

    private fun renderTrails() {
        section("Finger trails")
        val fingers = row()
        listOf("First finger", "Second finger").forEachIndexed { i, name ->
            fingers.addView(action(name) { finger = i; renderControls() }.apply {
                isSelected = finger == i
                background = controlSurface(finger == i)
                setTextColor(if (finger == i) chrome.selectedText else chrome.primaryText)
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        body.addView(fingers)
        val trail = currentTrail()
        fun styleLabel(s: TrailStyle) = s.name.lowercase().replaceFirstChar { it.uppercase() }
        body.addView(action("Style · ${styleLabel(trail.style)}  ›") {
            choose("Trail style", TrailStyle.entries, ::styleLabel, trail.style) { next ->
                editTrail {
                    it.copy(style = next, glow = if (next == TrailStyle.NEON && it.glow == 0) 65 else it.glow)
                }
            }
        })
        body.addView(action("Trail color · " + String.format("#%08X", trail.color)) {
            pickThemeColor(this, "Trail color", currentTrail().color, true) { value ->
                editTrail { it.copy(color = value) }
                renderControls()
            }
        })
        slider("Thickness (dp ×10)", 10, 120, (trail.thicknessDp * 10).roundToInt()) { v -> editTrail { it.copy(thicknessDp = v / 10f) } }
        slider("Particle size (dp ×10)", 40, 320, (trail.particleSizeDp * 10).roundToInt()) { v -> editTrail { it.copy(particleSizeDp = v / 10f) } }
        slider("Opacity (%)", 0, 100, trail.opacity) { v -> editTrail { it.copy(opacity = v) } }
        slider("Glow (%)", 0, 100, trail.glow) { v -> editTrail { it.copy(glow = v) } }
        slider("Spacing (dp ×10)", 60, 400, (trail.spacingDp * 10).roundToInt()) { v -> editTrail { it.copy(spacingDp = v / 10f) } }
        slider("Fade (ms; 0 = legacy lifetime)", 0, 1200, trail.fadeMs) { v -> editTrail { it.copy(fadeMs = v) } }
        body.addView(action("Decorative characters · ${trail.glyph}") {
            val input = EditText(this).apply { setSingleLine(true); setText(currentTrail().glyph); selectAll() }
            AlertDialog.Builder(this).setTitle("Trail characters or emoji")
                .setMessage("Separate alternating stamps with |, e.g. ✨|🦝|🐾. Up to 24 code points.")
                .setView(input).setNegativeButton("Cancel", null)
                .setPositiveButton("Apply") { _, _ -> editTrail { it.copy(glyph = input.text.toString()) }; renderControls() }
                .show().also(::styleDialog)
        })
        body.addView(Switch(this).apply {
            text = "Reduced motion"
            setTextColor(chrome.primaryText)
            isChecked = draft!!.appearance.reducedMotion
            setOnCheckedChangeListener { _, checked -> editAppearance { it.copy(reducedMotion = checked) } }
        })
    }

    private fun renderDensity() {
        section("Symbol density")
        val density = draft!!.appearance.density
        val choices: List<SymbolDensity?> = listOf(null, SymbolDensity.COMPACT, SymbolDensity.COMFORTABLE)
        fun label(value: SymbolDensity?) = when (value) {
            null -> "Device default"
            SymbolDensity.COMPACT -> "Compact"
            SymbolDensity.COMFORTABLE -> "Comfortable"
        }
        body.addView(action("Density · ${label(density)}  ›") {
            choose("Symbol density", choices, ::label, density) { selected ->
                editAppearance { it.copy(density = selected) }
            }
        })
        body.addView(text("Preview the picker to compare spacing and symbol size.", 14f))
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
                    .show().also(::styleDialog)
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
                progressTintList = ColorStateList.valueOf(chrome.highlightText)
                progressBackgroundTintList = ColorStateList.valueOf(chrome.controlSurface)
                thumbTintList = ColorStateList.valueOf(chrome.primaryText)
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
            .show().also(::styleDialog)
    }

    @Deprecated("Uses platform back for legacy API support")
    override fun onBackPressed() {
        if (draft != null) discard() else finish()
    }
}
