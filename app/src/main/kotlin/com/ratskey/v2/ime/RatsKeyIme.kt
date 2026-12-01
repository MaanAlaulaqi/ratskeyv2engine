package com.ratskey.v2.ime

import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.Language
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.GestureKeyboardView
import com.ratskey.v2.ui.SetupActivity
import com.ratskey.v2.ui.SymbolPicker
import com.ratskey.v2.ui.ThemeSurface
import com.ratskey.v2.ui.TouchBatch

class RatsKeyIme : InputMethodService(), GestureKeyboardView.Events, TypingSession.Observer {
    private lateinit var layouts: LayoutRepository
    private lateinit var selection: KeyboardSelection
    private lateinit var menuButton: Button
    private lateinit var recognitionCache: RecognitionCache
    private lateinit var session: TypingSession
    private lateinit var language: Language
    private lateinit var keyboard: GestureKeyboardView
    private lateinit var root: LinearLayout
    private lateinit var strip: LinearLayout
    private var popup: PopupWindow? = null
    private var picker: SymbolPicker? = null
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private val themes by lazy { ThemeStore(this) }
    private lateinit var feedback: KeyboardFeedback
    private val feedbackListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "key_sound" || key == "key_vibration") refreshFeedback()
            if (
                (key == "language" || key == "layout") &&
                    ::keyboard.isInitialized &&
                    isInputViewShown
            )
                keyboard.post { applySelection() }
        }
    private var layoutOverride = "default"
    private var shift = 0 // off, single, locked
    private var autoShift = false
    private var symbols = 0
    private var editorPolicy = EditorPolicy(true, false, false, false, false)
    private var lastShift = 0L
    private var candidateState = emptyList<WordCandidate>()
    private var typedToSave: String? = null

    override fun onCreate() {
        super.onCreate()
        val audio = getSystemService(android.media.AudioManager::class.java)
        feedback =
            KeyboardFeedback(
                { audio?.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD) },
                { event ->
                    if (::keyboard.isInitialized)
                        keyboard.performHapticFeedback(
                            when (event) {
                                FeedbackEvent.KEY ->
                                    android.view.HapticFeedbackConstants.KEYBOARD_TAP
                                FeedbackEvent.HOLD ->
                                    android.view.HapticFeedbackConstants.LONG_PRESS
                                FeedbackEvent.CURSOR ->
                                    android.view.HapticFeedbackConstants.CLOCK_TICK
                            }
                        )
                },
            )
        refreshFeedback()
        prefs.registerOnSharedPreferenceChangeListener(feedbackListener)
        layouts = LayoutRepository(this)
        selection = KeyboardSelection(prefs, layouts)
        language = selection.current().language
        layoutOverride = selection.current().layout
        recognitionCache =
            RecognitionCache(DictionaryRepository(applicationContext)) { code ->
                android.os.Handler(mainLooper).post {
                    if (::keyboard.isInitialized && language.code == code) renderStrip()
                }
            }
        session = TypingSession({ currentInputConnection }, recognitionCache, this)
        recognitionCache.warm(language)
    }

    override fun onCreateInputView(): View {
        root =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.rgb(22, 27, 36))
            }
        strip =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val toolbar =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
        toolbar.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(strip, LinearLayout.LayoutParams(-2, -1))
            },
            LinearLayout.LayoutParams(0, -1, 1f),
        )
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(56)))
        keyboard = GestureKeyboardView(this, layouts, this)
        menuButton =
            chip("☰") { showToolsMenu() }
                .apply {
                    contentDescription = "Keyboard menu"
                    textSize = 23f
                }
        toolbar.addView(menuButton, LinearLayout.LayoutParams(dp(52), -1))
        root.addView(keyboard, LinearLayout.LayoutParams(-1, -2))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                view.post { fitNavigationBar(view) }
                insets
            }
            root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                view.post { fitNavigationBar(view) }
            }
        }
        renderLayout()
        renderStrip()
        return root
    }

    override fun onBindInput() {
        super.onBindInput()
        if (::recognitionCache.isInitialized) recognitionCache.refreshPersonal(language)
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        refreshFeedback()
        if (::keyboard.isInitialized) {
            if (keyboard.isSymbolDragActive) {
                symbols = 0
                keyboard.resetTouches()
            } else if (keyboard.isTrackpadActive) keyboard.resetTouches()
        }
        val nextPolicy = EditorPolicy.from(attribute)
        session.autoCorrect = prefs.getBoolean("auto_correct", true)
        session.autoSpace = prefs.getBoolean("auto_space", false)
        session.autoCap = prefs.getBoolean("auto_cap", true)
        val next = selection.current()
        val nextLayout = next.layout
        val resumed =
            restarting &&
                next.language.code == language.code &&
                nextLayout == layoutOverride &&
                session.resume(attribute, language)
        editorPolicy = nextPolicy
        if (!resumed) {
            symbols = 0
            shift = 0
            autoShift = false
            dismissPopup()
            closePicker()
            if (::keyboard.isInitialized) keyboard.resetTouches()
            layoutOverride = nextLayout
            language = next.language
            recognitionCache.warm(language)
            session.begin(attribute, language)
        }
        renderLayout()
        renderStrip()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        applySelection()
        renderLayout()
        renderStrip()
    }

    override fun onFinishInput() {
        if (::session.isInitialized) session.end()
        dismissPopup()
        closePicker()
        if (::keyboard.isInitialized) keyboard.resetTouches()
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dismissPopup()
        closePicker()
        session.endTrackpad()
        if (::keyboard.isInitialized) {
            if (keyboard.isSymbolDragActive) {
                symbols = 0
                keyboard.resetTouches()
            } else if (finishingInput || keyboard.isTrackpadActive) keyboard.resetTouches()
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(feedbackListener)
        dismissPopup()
        picker?.close()
        if (::recognitionCache.isInitialized) recognitionCache.close()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.contentTopInsets = outInsets.visibleTopInsets
    }

    @android.annotation.TargetApi(30)
    private fun fitNavigationBar(panel: View) {
        val insets = panel.rootWindowInsets ?: return
        if (!panel.isLaidOut) return
        val bar =
            insets
                .getInsets(
                    android.view.WindowInsets.Type.navigationBars() or
                        android.view.WindowInsets.Type.captionBar()
                )
                .bottom
        val location = IntArray(2)
        panel.getLocationInWindow(location)
        val distance = panel.rootView.height - location[1] - panel.height
        val overlap = maxOf(0, bar - maxOf(0, distance))
        if (panel.paddingBottom != overlap) panel.setPadding(0, 0, 0, overlap)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd,
        )
        session.updateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd,
        )
        if (::keyboard.isInitialized && keyboard.isTrackpadActive && !session.trackpadActive)
            keyboard.resetTouches()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun renderLayout() {
        if (!::keyboard.isInitialized) return
        val (display, alpha) = layouts.names(language, layoutOverride)
        val selected =
            when {
                editorPolicy.numeric -> "kbd_numbers"
                editorPolicy.phone -> if (symbols == 0) "kbd_phone" else "kbd_phone_alt"
                symbols == 1 -> "kbd_alt"
                symbols == 2 -> "kbd_alt2"
                else -> display
            }
        keyboard.theme = themes.active()
        root.background = ThemeSurface(keyboard.theme.deck, keyboard.theme.deckFill)
        if (::menuButton.isInitialized) {
            menuButton.background = toolbarSurface()
            menuButton.setTextColor(keyboard.theme.text)
        }
        keyboard.showLayout(selected, alpha, "${language.code}:${editorPolicy.literal}:$symbols")
        session.setGeometry(keyboard.recognitionGeometry)
        keyboard.post {
            if (::keyboard.isInitialized) session.setGeometry(keyboard.recognitionGeometry)
        }
    }

    private fun refreshFeedback() {
        if (::feedback.isInitialized)
            feedback.settings =
                FeedbackSettings(
                    sound = prefs.getBoolean("key_sound", false),
                    vibration = prefs.getBoolean("key_vibration", false),
                )
    }

    override fun onFeedback(event: FeedbackEvent) = feedback.emit(event)

    override fun capital() = shift > 0

    private fun normalDictionaryField() =
        !editorPolicy.literal && symbols == 0 && !editorPolicy.numeric && !editorPolicy.phone

    override fun canRecognize() =
        normalDictionaryField() && recognitionCache.ready(language) != null

    override fun onSymbolDragStart(): Boolean {
        if (symbols != 0 || editorPolicy.numeric || editorPolicy.phone) return false
        symbols = 1
        renderLayout()
        return true
    }

    override fun onSymbolDragEnd(code: Int?, keepOpen: Boolean) {
        if (keepOpen) return
        if (code != null) {
            session.insertAlternate(String(Character.toChars(code)))
            feedback.emit(FeedbackEvent.KEY)
        }
        symbols = 0
        renderLayout()
    }

    override fun onModifier(code: Int) {
        when (code) {
            -1 -> {
                val now = android.os.SystemClock.uptimeMillis()
                shift =
                    when {
                        shift == 2 -> 0
                        shift == 1 && now - lastShift < 350 && !autoShift -> 2
                        shift == 1 -> 0
                        else -> 1
                    }
                autoShift = false
                lastShift = now
                keyboard.invalidate()
            }
            -2 -> {
                symbols = if (symbols == 0) 1 else 0
                renderLayout()
            }
            -6 -> {
                symbols = if (symbols == 2) 1 else 2
                renderLayout()
            }
        }
    }

    override fun onBatch(batch: TouchBatch) {
        val filtered =
            batch.taps.filter { tap ->
                when (tap.key.spec.code) {
                    -120 -> {
                        switchLanguage()
                        false
                    }
                    -1,
                    -2,
                    -6 -> {
                        onModifier(tap.key.spec.code)
                        false
                    }
                    -200 -> false
                    else -> true
                }
            }
        if (filtered.isNotEmpty() || batch.traces.isNotEmpty()) {
            session.setGeometry(keyboard.recognitionGeometry)
            if (shift == 1 && filtered.any { it.key.spec.code >= 0 }) {
                shift = 0
                autoShift = false
                keyboard.invalidate()
            }
            session.batch(batch.copy(taps = filtered))
        }
    }

    override fun editingGesturesEnabled() = !editorPolicy.literal && symbols == 0

    override fun punctuationLabel(value: Char): Char =
        if (language.code == "ar")
            when (value) {
                ',' -> '،'
                '?' -> '؟'
                ';' -> '؛'
                else -> value
            }
        else value

    override fun onPunctuation(value: Char) = session.punctuation(punctuationLabel(value))

    override fun onDeleteWord(bothSides: Boolean) = session.deleteWord(bothSides)

    override fun onTrackpadStart() = session.beginTrackpad()

    override fun onTrackpadMove(dx: Float, dy: Float) =
        session.moveTrackpad(dx, dy, resources.displayMetrics.density)

    override fun onTrackpadSelect(active: Boolean) = session.selectTrackpad(active)

    override fun onTrackpadEdge(horizontal: Int, vertical: Int) =
        session.edgeTrackpad(horizontal, vertical)

    override fun onTrackpadEnd() = session.endTrackpad()

    override fun onUpdateCursorAnchorInfo(
        cursorAnchorInfo: android.view.inputmethod.CursorAnchorInfo
    ) {
        super.onUpdateCursorAnchorInfo(cursorAnchorInfo)
        session.cursorAnchor(cursorAnchorInfo)
    }

    override fun onLongPress(key: PositionedKey, capital: Boolean): Boolean {
        return when (key.spec.code) {
            -120 -> {
                showLanguageMenu()
                true
            }
            -5 -> {
                session.deleteKey()
                true
            }
            10 -> {
                if (!editorPolicy.password) openPicker("emotes")
                !editorPolicy.password
            }
            else -> {
                val alternates = alternateChoices(key)
                if (alternates.isEmpty()) false
                else {
                    alternateMenu(key, alternates, capital)
                    true
                }
            }
        }
    }

    private fun alternateChoices(key: PositionedKey): List<String> {
        // The period's existing radial punctuation gesture takes precedence in ordinary text.
        if (key.spec.code == 46 && editingGesturesEnabled()) return emptyList()
        return KeyAlternates.choices(
            key.spec.code,
            key.spec.codes.drop(1),
            language.rtl,
            language.code,
        )
    }

    override fun secondaryHint(key: PositionedKey, capital: Boolean): String? =
        alternateChoices(key).firstOrNull()?.let {
            KeyAlternates.label(KeyAlternates.output(it, capital))
        }

    private fun alternateMenu(key: PositionedKey, values: List<String>, capital: Boolean) {
        if (!keyboard.isAttachedToWindow) return
        dismissPopup()
        val columns = minOf(5, values.size)
        val cell = dp(52)
        val grid =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setBackgroundColor(keyboard.theme.deck)
            }
        val window =
            PopupWindow(grid, cell * columns + dp(8), -2, false).apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(keyboard.theme.deck))
                isOutsideTouchable = true
                inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            }
        values.chunked(columns).forEach { items ->
            val row = LinearLayout(this)
            items.forEach { value ->
                val output = KeyAlternates.output(value, capital)
                val button =
                    chip(KeyAlternates.label(output)) {
                        window.dismiss()
                        feedback.emit(FeedbackEvent.KEY)
                        session.insertAlternate(output)
                        if (shift == 1) {
                            shift = 0
                            autoShift = false
                            keyboard.invalidate()
                        }
                    }
                button.isSoundEffectsEnabled = false
                row.addView(button, LinearLayout.LayoutParams(cell, cell))
            }
            grid.addView(row)
        }
        popup = window
        val location = IntArray(2).also(keyboard::getLocationOnScreen)
        val popupWidth = cell * columns + dp(8)
        val x =
            (location[0] + key.geometry.x + key.geometry.width / 2 - popupWidth / 2).coerceIn(
                0,
                (resources.displayMetrics.widthPixels - popupWidth).coerceAtLeast(0),
            )
        window.showAtLocation(keyboard, Gravity.BOTTOM or Gravity.LEFT, x, keyboard.height)
    }

    override fun autoCapitalize(enabled: Boolean) {
        if (shift != 2) {
            shift = if (enabled && !editorPolicy.literal) 1 else 0
            autoShift = enabled
        }
        if (::keyboard.isInitialized) keyboard.invalidate()
    }

    override fun candidates(words: List<WordCandidate>, typedWord: String?) {
        if (candidateState == words && typedToSave == typedWord) return
        candidateState = words
        typedToSave = typedWord
        if (::strip.isInitialized) renderStrip()
    }

    private fun chip(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 17f
            minWidth = dp(56)
            minimumWidth = dp(56)
            minimumHeight = 0
            setTextColor(keyboard.theme.text)
            background = toolbarSurface()
            tag = keyboard.theme
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(-2, -1).apply { marginEnd = dp(3) }
        }

    private fun toolbarSurface(): android.graphics.drawable.RippleDrawable {
        val theme = keyboard.theme
        val shape =
            ThemeSurface(
                theme.function,
                theme.functionFill,
                dp(9).toFloat(),
                theme.border,
                dp(1).toFloat(),
            )
        return android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33ffffff),
            shape,
            null,
        )
    }

    private fun renderStrip() {
        if (!::strip.isInitialized) return
        val items =
            buildList<Pair<String, () -> Unit>> {
                if (!editorPolicy.literal && candidateState.isNotEmpty()) {
                    candidateState.forEach { candidate ->
                        add(candidate.word to { session.choose(candidate) })
                    }
                } else if (normalDictionaryField() && recognitionCache.ready(language) == null) {
                    if (recognitionCache.unavailable(language))
                        add(
                            "${language.name}: dictionary unavailable · Retry" to
                                {
                                    recognitionCache.warm(language)
                                    renderStrip()
                                }
                        )
                    else add("Loading ${language.name}…" to {})
                } else {
                    if (!editorPolicy.password) {
                        add("☺ Emoji" to { openPicker("emoji") })
                        add("U+ Unicode" to { openPicker("unicode") })
                        add("Emotes" to { openPicker("emotes") })
                    } else add("Paste" to { session.paste() })
                }
                if (!editorPolicy.literal)
                    typedToSave?.let { word -> add("+ $word" to { session.saveTypedWord() }) }
            }
        // Reuse the same buttons rather than allocating and measuring a new hierarchy per word.
        for ((index, item) in items.withIndex()) {
            val (label, action) = item
            val button =
                if (index < strip.childCount) strip.getChildAt(index) as Button
                else chip(label, action).also { strip.addView(it) }
            if (button.text.toString() != label) button.text = label
            button.setTextColor(keyboard.theme.text)
            if (button.tag != keyboard.theme) {
                button.background = toolbarSurface()
                button.tag = keyboard.theme
            }
            button.setOnClickListener { action() }
            button.isEnabled = !label.startsWith("Loading ")
            button.visibility = View.VISIBLE
            button.textSize = if (candidateState.isEmpty() || editorPolicy.literal) 14f else 17f
        }
        for (index in items.size until strip.childCount) {
            val button = strip.getChildAt(index)
            button.visibility = View.GONE
            button.setOnClickListener(null)
        }
        (strip.parent as? HorizontalScrollView)?.scrollTo(0, 0)
    }

    private fun switchLanguage() {
        val previous = prefs.getString("previous_language", "en") ?: "en"
        if (previous != language.code) setLanguage(layouts.language(previous))
        else showLanguageMenu()
    }

    private fun showToolsMenu() {
        val actions =
            buildList<Pair<String, () -> Unit>> {
                if (!editorPolicy.password) {
                    add("Emoji" to { openPicker("emoji") })
                    add("Unicode" to { openPicker("unicode") })
                    add("Emotes" to { openPicker("emotes") })
                    add("Copy" to { session.copy() })
                }
                add("Paste" to { session.paste() })
                add("Language · ${language.name}" to { showLanguageMenu() })
                add("Layout · ${KeyboardSelection.choices[layoutOverride]}" to { showLayoutMenu() })
                add(
                    "Settings" to
                        {
                            startActivity(
                                Intent(this@RatsKeyIme, SetupActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                )
            }
        menu("Keyboard tools", actions)
    }

    private fun showLanguageMenu() =
        menu(
            "Keyboard language",
            layouts.languages.map { value -> value.name to { setLanguage(value) } },
            language.name,
        )

    private fun showLayoutMenu() {
        val choices =
            if (language.latin) KeyboardSelection.choices
            else mapOf("default" to "Language default")
        menu(
            "Keyboard layout",
            choices.map { (key, label) ->
                label to
                    {
                        selection.selectLayout(key)
                        applySelection()
                    }
            },
            KeyboardSelection.choices[layoutOverride],
        )
    }

    private fun setLanguage(value: Language) {
        selection.selectLanguage(value)
        applySelection()
    }

    private fun applySelection() {
        if (!::keyboard.isInitialized) return
        val next = selection.current()
        if (next.language.code == language.code && next.layout == layoutOverride) return
        dismissPopup()
        closePicker()
        keyboard.resetTouches()
        symbols = 0
        shift = 0
        autoShift = false
        session.changeLanguage(next.language)
        language = next.language
        layoutOverride = next.layout
        recognitionCache.warm(language)
        renderLayout()
        renderStrip()
    }

    private fun menu(
        title: String,
        actions: List<Pair<String, () -> Unit>>,
        selected: String? = null,
    ) {
        if (!::keyboard.isInitialized || !keyboard.isAttachedToWindow) return
        dismissPopup()
        val column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
        val window =
            PopupWindow(column, (keyboard.width - dp(16)).coerceAtLeast(dp(220)), -2, false).apply {
                setBackgroundDrawable(
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(keyboard.theme.deck)
                        cornerRadius = dp(16).toFloat()
                        setStroke(dp(1), keyboard.theme.border)
                    }
                )
                elevation = dp(8).toFloat()
                isOutsideTouchable = true
                inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            }
        val header =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                isBaselineAligned = false
            }
        header.addView(
            android.widget.TextView(this).apply {
                text = title
                textSize = 18f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(keyboard.theme.text)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { gravity = Gravity.CENTER_VERTICAL },
        )
        header.addView(
            chip("Close") { window.dismiss() },
            LinearLayout.LayoutParams(dp(76), dp(48)),
        )
        column.addView(header)
        actions.chunked(2).forEach { items ->
            val row = LinearLayout(this).apply { isBaselineAligned = false }
            items.forEach { (label, action) ->
                row.addView(
                    chip(label) {
                            window.dismiss()
                            action()
                        }
                        .apply {
                            textSize = 15f
                            if (label == selected) {
                                setTextColor(keyboard.theme.accent)
                                isSelected = true
                            }
                        },
                    LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    },
                )
            }
            if (items.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            column.addView(row)
        }
        popup = window
        window.showAtLocation(
            keyboard,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            0,
            keyboard.height,
        )
    }

    private fun dismissPopup() {
        popup?.dismiss()
        popup = null
    }

    private fun openPicker(mode: String) {
        if (!::root.isInitialized || editorPolicy.password) return
        closePicker()
        val panel =
            SymbolPicker(
                this,
                mode,
                keyboard.theme,
                { session.explicitText(it) },
                { closePicker() },
            )
        picker = panel
        keyboard.visibility = View.GONE
        root.getChildAt(0).visibility = View.GONE
        root.addView(
            panel,
            LinearLayout.LayoutParams(
                -1,
                keyboard.height.coerceAtLeast(
                    minOf(dp(390), (resources.displayMetrics.heightPixels * .65f).toInt())
                ),
            ),
        )
    }

    private fun closePicker() {
        val panel = picker ?: return
        picker = null
        panel.close()
        if (::root.isInitialized) {
            root.removeView(panel)
            root.getChildAt(0).visibility = View.VISIBLE
        }
        if (::keyboard.isInitialized) keyboard.visibility = View.VISIBLE
    }
}
