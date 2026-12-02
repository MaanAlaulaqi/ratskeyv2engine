package com.ratskey.v2.ui

import com.ratskey.v2.R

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
import com.ratskey.v2.layout.Language
import com.ratskey.v2.layout.LayoutPreference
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
    private var fontScopeLanguage: String? = null
    private val previewLayouts by lazy { LayoutRepository(this) }
    private var finger = 0
    private var newDraft = false
    private var beforeRandomize: KeyboardTheme? = null
    private var rollCount = 0
    private val lockedCategories = linkedSetOf<AppearanceCategory>()
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private val fonts by lazy { FontRepository(this) }
    private val groupTitles by lazy { listOf(getString(R.string.theme_colors), getString(R.string.theme_fonts), getString(R.string.theme_keys), getString(R.string.theme_trails), getString(R.string.theme_density), getString(R.string.theme_randomize)) }
    private val randomizeGroup get() = groupTitles.lastIndex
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
            fontScopeLanguage = state?.getString("fontScopeLanguage")?.takeIf { code -> previewLayouts.languages.any { it.code == code } }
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
        outState.putString("fontScopeLanguage", fontScopeLanguage)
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
        header(getString(R.string.appearance_profiles), getString(R.string.theme_library_subtitle))
        scrollBody()
        if (store.hasStorageIssue()) body.addView(text(getString(R.string.theme_storage_warning), 14f))
        body.addView(action(getString(R.string.theme_create_custom_profile)) { duplicate(store.active(), true) })
        body.addView(action(getString(R.string.theme_randomize_appearance)) { quickRandomize() })
        section(getString(R.string.theme_custom_profiles))
        val custom = store.profiles().filter { store.isCustom(it.name) }
        if (custom.isEmpty())
            body.addView(text(getString(R.string.theme_empty_custom_profiles), 14f))
        custom.forEach { profileRow(it, true) }
        section(getString(R.string.theme_built_in_profiles))
        store.presets.forEach { profileRow(it, false) }
        root.addView(action(getString(R.string.action_done)) { finish() })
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
            text(if (store.active().name == theme.name) getString(R.string.theme_profile_display, theme.name) else theme.name),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        line.addView(text("›", 22f))
        line.minimumHeight = dp(60)
        line.isFocusable = true
        line.contentDescription =
            getString(if (store.active().name == theme.name) R.string.theme_profile_active_description else R.string.theme_profile_description, theme.name)
        line.setOnClickListener { options(theme, custom) }
        body.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }

    private enum class ProfileAction(val labelRes: Int) {
        ACTIVATE(R.string.action_activate), EDIT(R.string.action_edit), RENAME(R.string.action_rename),
        DUPLICATE(R.string.action_duplicate), DUPLICATE_EDIT(R.string.theme_duplicate_edit), DELETE(R.string.action_delete)
    }

    private fun options(theme: KeyboardTheme, custom: Boolean) {
        val actions =
            if (custom) listOf(ProfileAction.ACTIVATE, ProfileAction.EDIT, ProfileAction.RENAME, ProfileAction.DUPLICATE, ProfileAction.DELETE)
            else listOf(ProfileAction.ACTIVATE, ProfileAction.DUPLICATE_EDIT)
        AlertDialog.Builder(this)
            .setTitle(theme.name)
            .setItems(actions.map { getString(it.labelRes) }.toTypedArray()) { _, index ->
                when (actions[index]) {
                    ProfileAction.ACTIVATE -> {
                        try {
                            store.select(theme.name)
                        } catch (_: IllegalArgumentException) {
                            Toast.makeText(this, getString(R.string.theme_storage_error), Toast.LENGTH_LONG).show()
                        }
                        renderLibrary()
                    }
                    ProfileAction.EDIT -> edit(theme)
                    ProfileAction.RENAME ->
                        nameDialog(getString(R.string.theme_rename_profile), theme.name) {
                            store.rename(theme.name, it)
                            renderLibrary()
                        }
                    ProfileAction.DUPLICATE -> duplicate(theme, true)
                    ProfileAction.DUPLICATE_EDIT -> duplicate(theme, true)
                    ProfileAction.DELETE ->
                        AlertDialog.Builder(this)
                            .setTitle(getString(R.string.theme_delete_confirm, theme.name))
                            .setMessage(getString(R.string.theme_this_removes_only_this_custom_profile))
                            .setNegativeButton(getString(R.string.action_cancel), null)
                            .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                                store.delete(theme.name)
                                renderLibrary()
                            }
                            .show().also(::styleDialog)
                }
            }
            .show().also(::styleDialog)
    }

    private fun duplicate(theme: KeyboardTheme, edit: Boolean) {
        val name = uniqueName("${theme.name} custom")
        nameDialog(getString(R.string.theme_new_custom_profile), name) {
            require(store.isNameAvailable(it))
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
                .setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.action_save), null)
                .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            try {
                apply(input.text.toString().trim())
                dialog.dismiss()
            } catch (_: IllegalArgumentException) {
                input.error = getString(R.string.theme_enter_a_unique_nonempty_profile_name)
            } catch (_: IllegalStateException) {
                input.error = getString(R.string.theme_storage_error)
            }
        }
    }

    private fun edit(theme: KeyboardTheme, isNew: Boolean = false) {
        resetRandomizeState()
        draft = theme
        newDraft = isNew
        baseline = if (isNew) theme else store.original(theme.name) ?: theme
        controlGroup = 0
        fontScopeLanguage = null
        finger = 0
        role = 0
        mode = 0
        renderEditor()
    }

    private val roles by lazy {
        listOf(
            getString(R.string.theme_keyboard_background),
            getString(R.string.theme_letter_keys),
            getString(R.string.theme_function_keys),
            getString(R.string.theme_key_text),
            getString(R.string.theme_accent),
            getString(R.string.theme_outline),
            getString(R.string.theme_pressed_keys),
        )
    }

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
        header(draft!!.name, getString(R.string.theme_custom_appearance_live_preview))
        val tabs = row()
        previewTabs.clear()
        listOf(getString(R.string.theme_keyboard), getString(R.string.theme_picker), getString(R.string.action_search), getString(R.string.theme_punctuation)).forEachIndexed { i, label ->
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
        val layouts = previewLayouts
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
        root.addView(keyboard, LinearLayout.LayoutParams(-1, dp(150)))
        sample = ThemeSampleView(this, draft!!).apply { visibility = View.GONE }
        root.addView(sample, LinearLayout.LayoutParams(-1, dp(150)))
        refreshPreview()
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
                refreshPreview()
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
        actions.addView(action(getString(R.string.action_cancel)) { discard() }, LinearLayout.LayoutParams(0, rowHeight, 1f))
        actions.addView(action(getString(R.string.action_save)) { saveDraft(false) },
            LinearLayout.LayoutParams(0, rowHeight, 1f))
        actions.addView(
            action(getString(R.string.theme_save_activate)) { saveDraft(true) },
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
        val active = KeyboardSelection(prefs, previewLayouts).current()
        val language = if (controlGroup == 1) fontScopeLanguage?.let(previewLayouts::language) ?: active.language else active.language
        val layout = LayoutPreference.resolve(language.latin, prefs.getString(LayoutPreference.key(language.code), null))
        val visual = if (controlGroup == 1 && fontScopeLanguage == null) draft!! else draft!!.forTypingLanguage(language.code)
        val (display, alpha) = previewLayouts.names(language, layout)
        keyboard?.theme = visual
        keyboard?.typography = KeyboardTypography.read(prefs, visual.appearance.typography)
        keyboard?.showLayout(display, alpha)
        sample?.theme = visual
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
            action(getString(R.string.theme_apply_palette_preset)) {
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.theme_palette_presets))
                    .setItems(store.presets.map { it.name }.toTypedArray()) { _, i ->
                        draft = store.presets[i].copy(name = draft!!.name, appearance = draft!!.appearance)
                        refreshPreview()
                        renderControls()
                    }
                    .show().also(::styleDialog)
            }
        )
        body.addView(
            action(getString(R.string.theme_reset_to_original)) {
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.theme_reset_profile_appearance))
                    .setNegativeButton(getString(R.string.action_cancel), null)
                    .setPositiveButton(getString(R.string.action_reset)) { _, _ ->
                        draft = baseline
                        refreshPreview()
                        renderControls()
                    }
                    .show().also(::styleDialog)
            }
        )
        section(getString(R.string.theme_color_roles))
        roles.forEachIndexed { i, label ->
            val line = row()
            line.addView(
                View(this).apply {
                    background = surface(value(i), 6).apply { setStroke(dp(1), chrome.mutedText) }
                },
                LinearLayout.LayoutParams(dp(34), dp(30)),
            )
            line.addView(
                action(getString(if (role == i) R.string.theme_editing_role else R.string.theme_role_navigation, label)) {
                    role = i
                    renderControls()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f),
            )
            body.addView(line)
            if (i == role) {
                body.addView(
                    action(getString(R.string.theme_base_color_value, String.format("#%06X", value(i) and 0xffffff))) {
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
        var candidate = base
        var suffix = 2
        while (!store.isNameAvailable(candidate)) candidate = "$base ${suffix++}"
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
        fontScopeLanguage = null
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
        nameDialog(getString(R.string.theme_save_as_new_profile), proposed) { name ->
            require(store.isNameAvailable(name))
            store.create(current.copy(name = name), baseline ?: current, activate = false)
            renderLibrary()
        }
    }

    private fun renderRandomize() {
        section(getString(R.string.theme_randomized_appearance))
        body.addView(text(getString(R.string.theme_randomize_note), 14f))
        val status = when {
            beforeRandomize != null -> getString(R.string.theme_random_preview_count, rollCount)
            rollCount > 0 -> getString(R.string.theme_previous_preview_restored)
            else -> getString(R.string.theme_ready_to_randomize)
        }
        body.addView(text(status, 15f).apply {
            if (android.os.Build.VERSION.SDK_INT >= 19)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
        val actions = row()
        val reroll = action(if (rollCount > 0) getString(R.string.theme_reroll) else getString(R.string.theme_randomize_preview)) {
            rollRandomize()
            mode = 0
            refreshPreview()
            showPreview()
            renderControls()
        }.apply { isEnabled = lockedCategories.size != AppearanceCategory.entries.size }
        actions.addView(reroll, LinearLayout.LayoutParams(0, -2, 1.5f))
        actions.addView(action(getString(R.string.theme_undo)) {
            val prior = beforeRandomize ?: return@action
            draft = prior
            beforeRandomize = null
            refreshPreview()
            showPreview()
            renderControls()
        }.apply { isEnabled = beforeRandomize != null }, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(actions)
        section(getString(R.string.theme_category_locks))
        val labels = mapOf(
            AppearanceCategory.COLORS to getString(R.string.theme_lock_colors),
            AppearanceCategory.FONTS to getString(R.string.theme_lock_fonts_typography),
            AppearanceCategory.KEYS to getString(R.string.theme_lock_keys),
            AppearanceCategory.TRAILS to getString(R.string.theme_lock_trails),
            AppearanceCategory.DENSITY to getString(R.string.theme_lock_density),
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
        body.addView(action(getString(R.string.theme_save_as_new)) { saveAsNew() })
    }

    private fun saveDraft(activate: Boolean) {
        val current = draft ?: return
        if (newDraft) {
            if (!store.isNameAvailable(current.name)) {
                Toast.makeText(this, getString(R.string.theme_that_profile_name_is_already_in_use), Toast.LENGTH_SHORT).show()
                return
            }
        }
        // Save the draft and its untouched reset baseline in one storage edit, only on confirmation.
        try {
            if (newDraft) store.create(current, baseline ?: current, activate)
            else store.save(current, activate)
            renderLibrary()
        } catch (_: IllegalStateException) {
            Toast.makeText(this, getString(R.string.theme_storage_error), Toast.LENGTH_LONG).show()
        } catch (_: IllegalArgumentException) {
            Toast.makeText(this, getString(R.string.theme_that_profile_name_is_already_in_use), Toast.LENGTH_LONG).show()
        }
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
            .setNegativeButton(getString(R.string.action_cancel), null).show().also(::styleDialog)
    }

    private fun fontControl(title: String, choice: FontChoice, language: Language?, update: (FontChoice) -> Unit) {
        section(title)
        val specimen = if (language?.rtl == true) "سلام · ١٢٣" else if (language == null && FontCatalog.find(choice.id)?.supportsArabic == true) "سلام · Aa · 123" else "Aa · typewriter · 123"
        body.addView(text(specimen, 24f).apply { typeface = fonts.resolveForText(choice, specimen) })
        body.addView(action("${fontLabel(choice.id)}  ›") {
            val ids = if (language == null) FontCatalog.ids else listOf(FontChoice.SYSTEM) +
                FontCatalog.entries.filter { if (language.rtl) it.supportsArabic else it.supportsLatin }.map { it.id }
            val options = if (choice.id in FontCatalog.ids && choice.id !in ids) ids + choice.id else ids
            // List adapter creates only a small window of sample views rather than loading the full catalog.
            val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, options) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                    val item = super.getView(position, convertView, parent) as TextView
                    val id = getItem(position) ?: FontChoice.SYSTEM
                    val specimen = if (language?.rtl == true) "سلام · ١٢٣" else if (language == null && FontCatalog.find(id)?.supportsArabic == true) "سلام · Aa 123" else "Aa 123"
                    item.text = "${fontLabel(id)} · $specimen"
                    item.typeface = fonts.resolveForText(FontChoice(id, 400), specimen)
                    item.setTextColor(chrome.primaryText)
                    return item
                }
            }
            AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(adapter, options.indexOf(choice.id)) { dialog, index ->
                    val id = options[index]
                    val weight = FontCatalog.find(id)?.supportedWeight(choice.weight) ?: choice.weight
                    update(FontChoice(id, weight))
                    dialog.dismiss()
                    renderControls()
                }
                .setNegativeButton(getString(R.string.action_cancel), null).show().also(::styleDialog)
        })
        val entry = FontCatalog.find(choice.id)
        val min = entry?.minWeight ?: 100
        val max = entry?.maxWeight ?: 900
        if (min == max) body.addView(text(getString(R.string.theme_fixed_weight, min), 13f))
        else slider(getString(R.string.theme_weight), min, max, choice.weight.coerceIn(min, max)) { update(choice.copy(weight = it)) }
    }

    private fun renderFonts() {
        val appearance = draft!!.appearance
        val scope = fontScopeLanguage
        val language = scope?.let(previewLayouts::language)
        val defaultLabel = getString(R.string.theme_font_default_all)
        fun scopeLabel(code: String?) = code?.let { previewLayouts.language(it).name } ?: defaultLabel
        section(getString(R.string.theme_font_language))
        body.addView(action(scopeLabel(scope)) {
            choose(getString(R.string.theme_font_language), listOf<String?>(null) + previewLayouts.languages.map { it.code },
                ::scopeLabel, scope) { selected ->
                fontScopeLanguage = selected
                refreshPreview()
            }
        })
        body.addView(text(getString(R.string.theme_font_scope_note), 14f))
        fun role(title: String, isKey: Boolean) {
            val override = scope?.let { appearance.languageFonts[it] }
            val explicit = if (isKey) override?.keyFont else override?.candidateFont
            val base = if (isKey) appearance.keyFont else appearance.candidateFont
            var reset: Button? = null
            fontControl(title, explicit ?: base, language) { choice ->
                editAppearance { current ->
                    if (scope == null) {
                        if (isKey) current.copy(keyFont = choice) else current.copy(candidateFont = choice)
                    } else {
                        val currentOverride = current.languageFonts[scope] ?: LanguageFontOverride()
                        current.withLanguageFonts(scope, if (isKey) currentOverride.copy(keyFont = choice)
                            else currentOverride.copy(candidateFont = choice))
                    }
                }
                reset?.apply { isEnabled = true; alpha = 1f }
            }
            if (scope != null) {
                reset = action(getString(if (isKey) R.string.theme_use_default_key_font else R.string.theme_use_default_candidate_font)) {
                    editAppearance { current ->
                        val existing = current.languageFonts[scope] ?: LanguageFontOverride()
                        current.withLanguageFonts(scope, if (isKey) existing.copy(keyFont = null)
                            else existing.copy(candidateFont = null))
                    }
                    renderControls()
                }.apply { isEnabled = explicit != null; alpha = if (isEnabled) 1f else .5f }
                body.addView(reset)
            }
        }
        role(getString(R.string.theme_key_label_font), true)
        role(getString(R.string.theme_candidate_and_toolbar_font), false)
        renderTextGlow()
        section(getString(R.string.theme_typography_size))
        val inherited = appearance.typography == null
        body.addView(action(if (inherited) getString(R.string.theme_override_default_sizes) else getString(R.string.theme_profile_sizes_use_device_defaults)) {
            val t = KeyboardTypography.read(prefs)
            editAppearance { it.copy(typography = if (inherited) ProfileTypography(t.keySp, t.hintSp, t.candidateSp, t.toolbarSp) else null) }
            renderControls()
        })
        if (inherited) {
            body.addView(text(getString(R.string.theme_inherits_typography_note), 14f))
            return
        }
        val typography = appearance.typography!!
        fun change(block: (ProfileTypography) -> ProfileTypography) {
            editAppearance { it.copy(typography = block(it.typography ?: typography)) }
        }
        slider(getString(R.string.theme_key_labels_sp), 14, 64, typography.keySp) { v -> change { it.copy(keySp = v) } }
        slider(getString(R.string.theme_hints_sp), 9, 16, typography.hintSp) { v -> change { it.copy(hintSp = v) } }
        slider(getString(R.string.theme_candidates_sp), 14, 24, typography.candidateSp) { v -> change { it.copy(candidateSp = v) } }
        slider(getString(R.string.theme_toolbar_sp), 12, 19, typography.toolbarSp) { v -> change { it.copy(toolbarSp = v) } }
    }

    private fun renderTextGlow() {
        section(getString(R.string.theme_text_glow))
        body.addView(text(getString(R.string.theme_text_glow_note), 14f))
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
        toggle(getString(R.string.theme_glow_on_key_labels), glow.keys) { update { g -> g.copy(keys = it) } }
        toggle(getString(R.string.theme_glow_on_secondary_hints), glow.hints) { update { g -> g.copy(hints = it) } }
        toggle(getString(R.string.theme_glow_on_candidates_toolbar), glow.candidates) { update { g -> g.copy(candidates = it) } }
        body.addView(action(getString(R.string.theme_glow_color_value, String.format("#%08X", glow.color))) {
            pickThemeColor(this, getString(R.string.theme_glow_color), draft!!.appearance.textGlow.color, true) { color ->
                update { it.copy(color = color) }
                renderControls()
            }
        })
        slider(getString(R.string.theme_glow_radius_dp_10), 0, 60, (glow.radiusDp * 10).roundToInt()) { v ->
            update { it.copy(radiusDp = v / 10f) }
        }
        slider(getString(R.string.theme_glow_intensity), 0, 100, glow.intensity) { v -> update { it.copy(intensity = v) } }
    }

    private fun renderKeys() {
        section(getString(R.string.theme_key_visuals))
        body.addView(text(getString(R.string.theme_key_visuals_note), 14f))
        val keys = draft!!.appearance.keys
        slider(getString(R.string.theme_corner_radius_dp_10), 0, 180, (keys.radiusDp * 10).roundToInt()) { v ->
            editAppearance { it.copy(keys = it.keys.copy(radiusDp = v / 10f)) }
        }
        slider(getString(R.string.theme_key_gap_dp_10), 0, 50, (keys.gapDp * 10).roundToInt()) { v ->
            editAppearance { it.copy(keys = it.keys.copy(gapDp = v / 10f)) }
        }
        slider(getString(R.string.theme_outline_width_dp_10), 0, 30, (keys.borderDp * 10).roundToInt()) { v ->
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
        section(getString(R.string.theme_finger_trails))
        val fingers = row()
        listOf(getString(R.string.theme_first_finger), getString(R.string.theme_second_finger)).forEachIndexed { i, name ->
            fingers.addView(action(name) { finger = i; renderControls() }.apply {
                isSelected = finger == i
                background = controlSurface(finger == i)
                setTextColor(if (finger == i) chrome.selectedText else chrome.primaryText)
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        body.addView(fingers)
        val trail = currentTrail()
        fun styleLabel(s: TrailStyle) = trailLabel(s)
        body.addView(action(getString(R.string.theme_trail_style_value, styleLabel(trail.style))) {
            choose(getString(R.string.theme_trail_style), TrailStyle.entries, ::styleLabel, trail.style) { next ->
                editTrail {
                    it.copy(style = next, glow = if (next == TrailStyle.NEON && it.glow == 0) 65 else it.glow)
                }
            }
        })
        body.addView(action(getString(R.string.theme_trail_color_value, String.format("#%08X", trail.color))) {
            pickThemeColor(this, getString(R.string.theme_trail_color), currentTrail().color, true) { value ->
                editTrail { it.copy(color = value) }
                renderControls()
            }
        })
        slider(getString(R.string.theme_thickness_dp_10), 10, 120, (trail.thicknessDp * 10).roundToInt()) { v -> editTrail { it.copy(thicknessDp = v / 10f) } }
        slider(getString(R.string.theme_particle_size_dp_10), 40, 320, (trail.particleSizeDp * 10).roundToInt()) { v -> editTrail { it.copy(particleSizeDp = v / 10f) } }
        slider(getString(R.string.theme_opacity), 0, 100, trail.opacity) { v -> editTrail { it.copy(opacity = v) } }
        slider(getString(R.string.theme_glow), 0, 100, trail.glow) { v -> editTrail { it.copy(glow = v) } }
        slider(getString(R.string.theme_spacing_dp_10), 60, 400, (trail.spacingDp * 10).roundToInt()) { v -> editTrail { it.copy(spacingDp = v / 10f) } }
        slider(getString(R.string.theme_fade_ms_0_legacy_lifetime), 0, 1200, trail.fadeMs) { v -> editTrail { it.copy(fadeMs = v) } }
        body.addView(action(getString(R.string.theme_decorative_characters, trail.glyph)) {
            val input = EditText(this).apply { setSingleLine(true); setText(currentTrail().glyph); selectAll() }
            AlertDialog.Builder(this).setTitle(getString(R.string.theme_trail_characters_or_emoji))
                .setMessage(getString(R.string.theme_trail_glyph_note))
                .setView(input).setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.action_apply)) { _, _ -> editTrail { it.copy(glyph = input.text.toString()) }; renderControls() }
                .show().also(::styleDialog)
        })
        body.addView(Switch(this).apply {
            text = getString(R.string.theme_reduced_motion)
            setTextColor(chrome.primaryText)
            isChecked = draft!!.appearance.reducedMotion
            setOnCheckedChangeListener { _, checked -> editAppearance { it.copy(reducedMotion = checked) } }
        })
    }

    private fun renderDensity() {
        section(getString(R.string.symbol_density))
        val density = draft!!.appearance.density
        val choices: List<SymbolDensity?> = listOf(null, SymbolDensity.COMPACT, SymbolDensity.COMFORTABLE)
        fun label(value: SymbolDensity?) = when (value) {
            null -> getString(R.string.theme_device_default)
            SymbolDensity.COMPACT -> getString(R.string.density_compact)
            SymbolDensity.COMFORTABLE -> getString(R.string.density_comfortable)
        }
        body.addView(action(getString(R.string.theme_density_value, label(density))) {
            choose(getString(R.string.symbol_density), choices, ::label, density) { selected ->
                editAppearance { it.copy(density = selected) }
            }
        })
        body.addView(text(getString(R.string.theme_density_preview_note), 14f))
    }

    private fun renderFill() {
        val current = fill()
        body.addView(
            action(
                getString(R.string.theme_fill_value, fillLabel(current.mode))
            ) {
                val options = FillMode.entries
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.theme_fill_type))
                    .setSingleChoiceItems(
                        options.map { fillLabel(it).lowercase(java.util.Locale.getDefault()) }.toTypedArray(),
                        current.mode.ordinal,
                    ) { dialog, i ->
                        var next = current.copy(mode = options[i])
                        if (next.mode != FillMode.SOLID && next.colors.distinct().size == 1)
                            next = next.color(0, value(role)).color(1, blendWhite(value(role)))
                        changeFill(next)
                        dialog.dismiss()
                        renderControls()
                    }
                    .setNegativeButton(getString(R.string.action_cancel), null)
                    .show().also(::styleDialog)
            }
        )
        if (current.mode == FillMode.SOLID) return
        if (role != 0)
            body.addView(
                action(
                    getString(R.string.theme_gradient_scope, getString(if (current.continuous) R.string.theme_across_keyboard else R.string.theme_individual_keys))
                ) {
                    changeFill(fill().copy(continuous = !fill().continuous))
                    renderControls()
                }
            )
        if (current.mode == FillMode.LINEAR)
            slider(getString(R.string.theme_angle), 0, 359, current.angle) { changeFill(fill().copy(angle = it)) }
        else {
            slider(getString(R.string.theme_center_x), 0, 100, current.centerX) {
                changeFill(fill().copy(centerX = it))
            }
            slider(getString(R.string.theme_center_y), 0, 100, current.centerY) {
                changeFill(fill().copy(centerY = it))
            }
            slider(getString(R.string.theme_radius), 10, 150, current.radius) { changeFill(fill().copy(radius = it)) }
        }
        section(getString(R.string.theme_color_stops))
        current.colors.forEachIndexed { i, color ->
            val line = row()
            line.addView(
                View(this).apply { background = surface(color, 5) },
                LinearLayout.LayoutParams(dp(32), dp(30)),
            )
            line.addView(
                action(getString(R.string.theme_stop_position, i+1, current.positions[i])) {
                    pickThemeColor(this, getString(R.string.theme_gradient_stop, i+1), fill().colors[i], true) {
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
                        .apply { contentDescription = getString(R.string.theme_remove_stop, i+1) },
                    LinearLayout.LayoutParams(dp(48), dp(48)),
                )
            body.addView(line)
            if (i in 1 until current.colors.lastIndex)
                slider(
                    getString(R.string.theme_position),
                    current.positions[i - 1],
                    current.positions[i + 1],
                    current.positions[i],
                ) {
                    changeFill(fill().position(i, it))
                }
        }
        if (current.colors.size < 12)
            body.addView(
                action(getString(R.string.theme_add_color_stop)) {
                    changeFill(fill().addStop())
                    renderControls()
                }
            )
        body.addView(
            action(getString(R.string.theme_reverse_gradient)) {
                changeFill(fill().reverse())
                renderControls()
            }
        )
    }

    private fun slider(label: String, min: Int, max: Int, current: Int, change: (Int) -> Unit) {
        val labelView = text(getString(R.string.theme_slider_value, label, current), 14f)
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
                                labelView.text = getString(R.string.theme_slider_value, label, min+progress)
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
            .setTitle(getString(R.string.theme_discard_unsaved_changes))
            .setNegativeButton(getString(R.string.theme_keep_editing), null)
            .setPositiveButton(getString(R.string.theme_discard)) { _, _ -> renderLibrary() }
            .show().also(::styleDialog)
    }

    @Deprecated("Uses platform back for legacy API support")
    override fun onBackPressed() {
        if (draft != null) discard() else finish()
    }
}
