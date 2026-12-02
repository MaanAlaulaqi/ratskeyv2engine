package com.ratskey.v2.ime

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.ratskey.engine.GestureTrace
import com.ratskey.engine.KeyboardGeometry
import com.ratskey.engine.RecognitionResult
import com.ratskey.engine.WordCandidate
import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.data.AdaptiveWordPreferences
import com.ratskey.v2.layout.Language
import com.ratskey.v2.ui.KeyTap
import com.ratskey.v2.ui.TouchBatch

/**
 * Owns one editor's composing state. Input and recognition execute in order on the input thread,
 * against a dictionary snapshot already prepared off-thread.
 */
class TypingSession(
    private val connection: () -> InputConnection?,
    private val cache: RecognitionCache,
    private val observer: Observer,
    adaptivePreferences: AdaptiveWordPreferences? = null,
) {
    interface Observer {
        fun candidates(words: List<WordCandidate>, typedWord: String?)

        fun autoCapitalize(enabled: Boolean)
    }

    private val selection = SelectionState()
    private val adaptive = AdaptiveSwipeLearning(adaptivePreferences)
    private val trackpad =
        CursorTrackpad(connection) { start, end ->
            val accepted = connection()?.setSelection(start, end) == true
            if (accepted) selection.expectSelection(start, end)
            accepted
        }
    private var composing = ""
    private var explicitAlternate = false
    private var compositionNeedsRestore = false
    private var reportedComposition = false

    private data class EditorIdentity(
        val packageName: String?,
        val fieldId: Int,
        val inputType: Int,
    )

    private var identity: EditorIdentity? = null
    private val traces = mutableListOf<GestureTrace>()
    private var swipeComplete = false
    private enum class PendingSpace { SWIPE, PUNCTUATION }
    private var pendingSpace: PendingSpace? = null
    private var currentCandidates = emptyList<WordCandidate>()
    private var rawSwipeCandidates = emptyList<WordCandidate>()

    private data class CompletedCorrection(val text: String, val delimiter: String)

    private var completedCorrection: CompletedCorrection? = null
    private var eligibleToLearn: String? = null
    private var language: Language? = null
    private var geometry: KeyboardGeometry? = null
    private var policy = EditorPolicy(true, false, false, false, false)
    private var editorOptions = 0
    private var typingPreferences = TypingPreferences()
    private var formatting = typingPreferences.effective(policy)

    fun updateAdaptiveRankingEnabled(enabled: Boolean) {
        updateTypingPreferences(typingPreferences.copy(adaptiveWordRanking = enabled))
    }

    private val adaptiveEligible: Boolean
        get() = identity != null && typingPreferences.adaptiveAllowed(policy)

    /** The current preference generation also scopes future transient editor evaluations. */
    internal val adaptiveResetRevision: Long
        get() = adaptive.revision

    /** Keep the existing editor text intact when ranking preferences change. */
    private fun refreshSwipeRanking() {
        val lang = language?.code ?: return
        if (!swipeComplete || rawSwipeCandidates.isEmpty() || currentCandidates.isEmpty()) return
        val ranked = adaptive.rank(lang, rawSwipeCandidates, adaptiveEligible)
        if (ranked != currentCandidates) {
            currentCandidates = ranked
            observer.candidates(ranked, null)
        }
    }

    fun updateTypingPreferences(value: TypingPreferences) {
        val reset = typingPreferences.adaptiveResetRevision != value.adaptiveResetRevision
        val rankingChanged = reset || typingPreferences.adaptiveWordRanking != value.adaptiveWordRanking
        if (reset) adaptive.cancel()
        typingPreferences = value
        adaptive.setEnabled(value.adaptiveWordRanking)
        refreshFormatting()
        if (rankingChanged) refreshSwipeRanking()
    }

    private fun refreshFormatting() {
        formatting = typingPreferences.effective(policy)
        when (pendingSpace) {
            PendingSpace.SWIPE -> if (!formatting.spaceAfterSwipe) pendingSpace = null
            PendingSpace.PUNCTUATION -> if (!formatting.spaceAfterPunctuation) pendingSpace = null
            null -> Unit
        }
    }

    fun begin(info: EditorInfo, language: Language) {
        trackpad.end()
        clearLocal()
        selection.reset(info.initialSelStart, info.initialSelEnd)
        policy = EditorPolicy.from(info)
        refreshFormatting()
        identity = EditorIdentity(info.packageName, info.fieldId, info.inputType)
        this.language = language
        editorOptions = info.imeOptions
        observer.autoCapitalize(
            formatting.capitalize && language.capitalization && info.initialSelStart == 0
        )
    }

    /** Resume only a verified normal editor; never carry state across password boundaries. */
    fun resume(info: EditorInfo, language: Language): Boolean {
        trackpad.end()
        // Restarted or reconfigured editors must not finalize older preference events.
        adaptive.cancel()
        val next = EditorPolicy.from(info)
        if (
            policy.literal ||
                next.literal ||
                this.language?.code != language.code ||
                identity != EditorIdentity(info.packageName, info.fieldId, info.inputType) ||
                !selection.canResume(info.initialSelStart, info.initialSelEnd)
        )
            return false
        if (composing.isNotEmpty()) {
            val editor = connection() ?: return false
            if (editor.getTextBeforeCursor(composing.length, 0)?.toString() != composing)
                return false
            val cursor = if (info.initialSelEnd >= 0) info.initialSelEnd else selection.cursorEnd
            if (cursor < composing.length) return false
            selection.restoreComposition(cursor, composing.length)
            compositionNeedsRestore = true
        }
        val learningChanged = policy.learning != next.learning
        policy = next
        refreshFormatting()
        if (learningChanged) clearCandidates() else refreshSwipeRanking()
        editorOptions = info.imeOptions
        return true
    }

    /**
     * Some editors drop their composing span during a restart despite retaining the text. Restore a
     * verified span before replacing it, never append a second copy of the prefix.
     */
    private fun reconcileComposition(replaceCompleted: Boolean = false) {
        if (!compositionNeedsRestore || policy.literal || (swipeComplete && !replaceCompleted))
            return
        compositionNeedsRestore = false
        if (composing.isEmpty()) return
        val editor = connection() ?: return clearLocal()
        val start = selection.compositionOrigin ?: return clearLocal()
        val end = selection.cursorEnd
        if (
            editor.getTextBeforeCursor(composing.length, 0)?.toString() != composing ||
                !editor.setComposingRegion(start, end)
        ) {
            clearLocal()
            selection.finishComposition()
        }
    }

    fun end() {
        trackpad.end()
        clearLocal()
        identity = null
    }

    fun setGeometry(value: KeyboardGeometry?) {
        geometry = value
    }

    fun changeLanguage(value: Language) {
        run {
            finishWord()
            language = value
            pendingSpace = null
            observer.autoCapitalize(false)
        }
    }

    private fun clearLocal() {
        adaptive.cancel()
        composing = ""
        explicitAlternate = false
        compositionNeedsRestore = false
        reportedComposition = false
        traces.clear()
        swipeComplete = false
        pendingSpace = null
        clearCandidates()
    }

    private fun clearCandidates() {
        currentCandidates = emptyList()
        rawSwipeCandidates = emptyList()
        completedCorrection = null
        eligibleToLearn = null
        observer.candidates(emptyList(), null)
    }

    private inline fun recognize(
        operation: (WordRecognitionEngine) -> RecognitionResult,
        result: (RecognitionResult?) -> Unit,
    ) {
        val engine = language?.let(cache::ready)
        result(if (engine == null) null else runCatching { operation(engine) }.getOrNull())
    }

    fun batch(batch: TouchBatch) {
        run {
            reconcileComposition()
            if (!policy.literal && batch.gesture && batch.traces.isNotEmpty()) {
                prepareNextWord()
                val input = (traces + batch.traces).distinctBy { it.tag }
                recognize({ it.analyze(input) }) { result ->
                    val raw = result?.candidates.orEmpty()
                    val lang = language?.code.orEmpty()
                    val revision = adaptive.revision
                    val choices = adaptive.rank(lang, raw, adaptiveEligible)
                    if (choices.isNotEmpty()) {
                        composing = choices.first().word
                        val composed = composeText(composing)
                        adaptive.start(lang, composing, composed && adaptiveEligible, revision)
                        swipeComplete = true
                        pendingSpace = if (formatting.spaceAfterSwipe) PendingSpace.SWIPE else null
                        traces.clear()
                        currentCandidates = choices
                        rawSwipeCandidates = raw
                        observer.candidates(choices, null)
                    } else {
                        // A failed swipe never invents a dictionary word.
                        batch.taps.filter { it.trace?.keys?.size == 1 }.forEach(::tap)
                    }
                }
            } else {
                batch.taps.forEach(::tap)
            }
        }
    }

    private fun tap(tap: KeyTap) {
        val code = tap.key.spec.code
        when (code) {
            -5 -> delete()
            -111 -> cursor(-1)
            -112 -> cursor(1)
            10 -> enter()
            else -> {
                if (code < 0 || !Character.isValidCodePoint(code)) return
                val value = if (tap.capital) Character.toUpperCase(code) else code
                val char = String(Character.toChars(value))
                insert(char, tap.trace)
            }
        }
    }

    fun explicitText(value: String) {
        run {
            reconcileComposition()
            if (policy.literal) commitText(value)
            else {
                prepareNextWord()
                val geo = geometry
                val lang = language
                if (geo != null && lang != null && value.all { Character.isLetter(it) }) {
                    value.forEachIndexed { i, char ->
                        WordRecognitionEngine.typedTrace(
                                android.os.SystemClock.uptimeMillis() + i,
                                geo,
                                char,
                                lang.rules.mapping,
                            )
                            ?.let { traces.add(it) }
                    }
                    composing += value
                    composeText(composing)
                    clearCandidates()
                } else {
                    finishWord()
                    commitText(value)
                    pendingSpace = null
                }
            }
        }
    }

    /**
     * Commits one explicitly selected catalog item literally, even when all its characters are
     * letters. Unlike ordinary explicit typing, it cannot become a recognition trace or later
     * correction candidate. Preserve the established pending swipe/punctuation spacing.
     *
     * Returns true only if the editor accepted the symbol commit; callers may then record a
     * recent symbol. An ended session or protected editor always rejects it.
     */
    fun insertSymbol(value: String): Boolean {
        if (value.isEmpty() || policy.password) return false
        val editorIdentity = identity ?: return false
        val editor = connection() ?: return false
        reconcileComposition()
        if (!policy.literal) {
            prepareNextWord()
            finishWord()
        }
        // Defensive recheck after observer callbacks during composition cleanup.
        if (connection() !== editor || identity != editorIdentity || policy.password) return false
        if (!editor.commitText(value, 1)) return false
        selection.replaceText(value.length, false)
        return true
    }

    fun insertAlternate(value: String) {
        reconcileComposition()
        if (policy.literal) {
            commitText(value)
            return
        }
        if (value.length == 1 && value[0] in language?.nonletters.orEmpty()) {
            insert(value, null)
            return
        }
        if (
            value.all {
                Character.isLetter(it) ||
                    Character.getType(it) == Character.NON_SPACING_MARK.toInt()
            }
        ) {
            // Keep deliberately selected marks attached to their base letter and do not silently
            // autocorrect an explicitly selected accent away when a delimiter is typed.
            if (value.length == 1) insert(value, null) else explicitText(value)
            explicitAlternate = true
        } else explicitText(value)
    }

    private fun insert(value: String, trace: GestureTrace?) {
        val editor = connection() ?: return
        if (policy.literal) {
            commitText(value)
            return
        }
        val wordPart =
            value.length == 1 &&
                (Character.isLetter(value[0]) ||
                    (composing.isNotEmpty() && value[0] in language?.nonletters.orEmpty()) ||
                    Character.getType(value[0]) == Character.NON_SPACING_MARK.toInt())
        if (wordPart) {
            prepareNextWord()
            composing += value
            if (trace != null) traces.add(trace)
            else if (value.length == 1 && Character.isLetter(value[0])) {
                val geo = geometry
                val lang = language
                if (geo != null && lang != null)
                    WordRecognitionEngine.typedTrace(
                            android.os.SystemClock.uptimeMillis(),
                            geo,
                            value[0],
                            lang.rules.mapping,
                        )
                        ?.let(traces::add)
            }
            composeText(composing)
            clearCandidates()
        } else {
            // Explicit spaces satisfy pending automatic spacing without duplication.
            val typed = composing
            val geo = geometry
            val input = traces.toList()
            if (
                policy.suggestions &&
                    (!policy.address || formatting.correctTypedWords) &&
                    !swipeComplete &&
                    geo != null &&
                    input.isNotEmpty() &&
                    (typed.length > 1 || typed == "i")
            ) {
                recognize({ it.correct(input, geo, typed) }) { result ->
                    val choices = result?.candidates.orEmpty()
                    if (
                        formatting.correctTypedWords &&
                            !explicitAlternate &&
                            // French source lexicon tokenizes elisions separately; never
                            // replace a manually entered contraction with an unrelated word.
                            !(language?.code in setOf("fr", "it") &&
                                '\'' in typed &&
                                result?.wordFound == null) &&
                            choices.isNotEmpty() &&
                            typed.none {
                                Character.getType(it) == Character.NON_SPACING_MARK.toInt()
                            }
                    ) {
                        composing = choices.first().word
                        composeText(composing)
                    }
                    val committed = composing
                    finishWord()
                    commitDelimiter(value)
                    currentCandidates = choices
                    completedCorrection = CompletedCorrection(committed, value)
                    eligibleToLearn =
                        typed.takeIf {
                            policy.learning && result != null && result.wordFound == null
                        }
                    observer.candidates(choices, eligibleToLearn)
                }
            } else {
                finishWord(acceptSwipe = true)
                commitDelimiter(value)
            }
        }
    }

    private fun prepareNextWord() {
        if (swipeComplete) finishWord(keepSpace = true, acceptSwipe = true)
        if (pendingSpace != null) {
            commitText(" ")
            pendingSpace = null
        }
    }

    private fun finishWord(keepSpace: Boolean = false, acceptSwipe: Boolean = false) {
        val editor = connection()
        val word = composing
        val lang = language?.code.orEmpty()
        val editorIdentity = identity
        // Only deliberate forward progress accepts a swipe. Cursor moves, deletions, editor
        // restarts and session disposal must not reinforce a merely visible candidate.
        val verify = acceptSwipe && swipeComplete && adaptiveEligible && adaptive.pending &&
            editor != null && selection.compositionOrigin?.plus(word.length) == selection.cursorEnd &&
            selection.canResume(selection.cursorEnd, selection.cursorEnd) && verifiedWord(editor, word)
        val finished = word.isNotEmpty() && editor?.finishComposingText() == true
        if (verify && finished && connection() === editor &&
            identity == editorIdentity && adaptiveEligible && language?.code == lang &&
            verifiedWord(editor, word)
        ) adaptive.finish(lang, word, true)
        else adaptive.cancel()
        selection.finishComposition()
        composing = ""
        explicitAlternate = false
        compositionNeedsRestore = false
        reportedComposition = false
        traces.clear()
        swipeComplete = false
        if (!keepSpace) pendingSpace = null
        clearCandidates()
    }

    private fun verifiedWord(editor: InputConnection, word: String): Boolean =
        word.isNotEmpty() && runCatching {
            editor.getSelectedText(0).isNullOrEmpty() &&
                editor.getTextBeforeCursor(word.length, 0)?.toString() == word
        }.getOrDefault(false)

    private fun commitDelimiter(value: String) {
        val editor = connection() ?: return
        val previous = if (formatting.doubleSpacePeriod && value == " ")
            editor.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        else ""
        if (
            formatting.doubleSpacePeriod && value == " " &&
                previous.length == 2 &&
                previous.last() == ' ' &&
                previous.first().isLetterOrDigit()
        ) {
            deleteBefore(1)
            commitText(". ")
            observer.autoCapitalize(formatting.capitalize && language?.capitalization == true)
        } else {
            commitText(value)
            val sentence = value in listOf(".", "!", "?", "؟")
            if (formatting.spaceAfterPunctuation && (sentence || value in listOf(",", ":", ";", "،", "؛")))
                pendingSpace = PendingSpace.PUNCTUATION
            if (sentence && formatting.capitalize && language?.capitalization == true)
                observer.autoCapitalize(true)
        }
    }

    fun choose(candidate: WordCandidate) {
        run {
            reconcileComposition(replaceCompleted = true)
            if (policy.literal || candidate !in currentCandidates) return@run
            val editor = connection() ?: return@run
            if (swipeComplete) {
                val previous = composing
                val valid = !adaptive.pending || verifiedWord(editor, previous)
                composing = candidate.word
                val composed = composeText(composing)
                adaptive.choose(language?.code.orEmpty(), previous, composing,
                    valid && composed && adaptiveEligible)
            } else {
                val correction = completedCorrection ?: return@run
                val previous = correction.text + correction.delimiter
                // A selection change or an app rewrite invalidates the old range.
                if (editor.getTextBeforeCursor(previous.length, 0)?.toString() != previous) {
                    clearCandidates()
                    return@run
                }
                editor.beginBatchEdit()
                try {
                    deleteBefore(previous.length)
                    commitText(candidate.word + correction.delimiter)
                } finally {
                    editor.endBatchEdit()
                }
            }
            clearCandidates()
        }
    }

    fun saveTypedWord() {
        run {
            val word = eligibleToLearn ?: return@run
            val lang = language ?: return@run
            if (policy.learning && !policy.literal) cache.save(lang, word)
            clearCandidates()
        }
    }

    /** URL suffixes are literal, even after a composing swipe word. */
    fun appendDomainSuffix(value: String) {
        run {
            if (!policy.webAddress || value !in DomainSuffixes.values) return@run
            reconcileComposition()
            finishWord()
            commitText(value)
        }
    }

    fun punctuation(value: Char) {
        reconcileComposition()
        insert(value.toString(), null)
    }

    fun deleteWord(bothSides: Boolean) {
        if (!policy.editingGestures) return
        val editor = connection() ?: return
        finishWord()
        if (!editor.getSelectedText(0).isNullOrEmpty()) {
            commitText("")
            return
        }
        val before = editor.getTextBeforeCursor(4096, 0)?.toString() ?: return
        val after = if (bothSides) editor.getTextAfterCursor(4096, 0)?.toString().orEmpty() else ""
        val (left, right) =
            WordDeletion.lengths(before, after, language?.nonletters.orEmpty(), bothSides)
        if (left + right > 0 && editor.deleteSurroundingText(left, right))
            selection.deleteBefore(left)
    }

    fun deleteKey() = run { delete() }

    private fun delete() {
        adaptive.cancel()
        reconcileComposition(replaceCompleted = true)
        val editor = connection() ?: return
        pendingSpace = null
        if (!policy.literal && composing.isNotEmpty()) {
            val end = composing.offsetByCodePoints(composing.length, -1)
            val removedLetter = Character.isLetter(composing.codePointAt(end))
            composing = composing.substring(0, end)
            composeText(composing)
            if (removedLetter && traces.isNotEmpty()) traces.removeAt(traces.lastIndex)
            swipeComplete = false
            clearCandidates()
            if (composing.isEmpty()) {
                explicitAlternate = false
                editor.finishComposingText()
                selection.finishComposition()
            }
        } else {
            sendKey(KeyEvent.KEYCODE_DEL)
        }
    }

    fun beginTrackpad(): Boolean {
        if (policy.password) return false
        finishWord()
        return trackpad.begin()
    }

    fun moveTrackpad(dx: Float, dy: Float, density: Float) = trackpad.move(dx, dy, density)

    fun selectTrackpad(active: Boolean) = trackpad.selectMode(active)

    fun edgeTrackpad(horizontal: Int, vertical: Int) = trackpad.edge(horizontal, vertical)

    val trackpadActive: Boolean
        get() = trackpad.active

    fun endTrackpad() = trackpad.end()

    fun cursorAnchor(info: android.view.inputmethod.CursorAnchorInfo) = trackpad.anchor(info)

    private fun cursor(direction: Int) {
        finishWord()
        sendKey(if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    private fun enter() {
        finishWord(acceptSwipe = true)
        val action = editorOptions and EditorInfo.IME_MASK_ACTION
        if (
            action != EditorInfo.IME_ACTION_NONE &&
                action != EditorInfo.IME_ACTION_UNSPECIFIED &&
                editorOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0
        ) {
            if (connection()?.performEditorAction(action) == true) return
        }
        sendKey(KeyEvent.KEYCODE_ENTER)
    }

    private fun composeText(value: String): Boolean {
        val accepted = connection()?.setComposingText(value, 1) == true
        if (accepted) selection.replaceText(value.length, true)
        return accepted
    }

    private fun commitText(value: String) {
        if (connection()?.commitText(value, 1) == true) selection.replaceText(value.length, false)
    }

    private fun deleteBefore(length: Int) {
        if (connection()?.deleteSurroundingText(length, 0) == true) selection.deleteBefore(length)
    }

    private fun sendKey(code: Int) {
        selection.acceptUnknownUpdate()
        connection()?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        connection()?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun updateSelection(
        oldStart: Int,
        oldEnd: Int,
        start: Int,
        end: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        val external = selection.update(oldStart, oldEnd, start, end)
        if (!external) {
            // A valid cursor acknowledgement may report a missing composing span after restart.
            if (
                !policy.literal &&
                    composing.isNotEmpty() &&
                    selection.canResume(start, end) &&
                    start >= 0
            ) {
                val hasRegion = candidatesStart >= 0 && candidatesEnd >= 0
                if (reportedComposition && !hasRegion) compositionNeedsRestore = true
                reportedComposition = hasRegion
            }
            return
        }
        trackpad.end()
        if (!policy.literal && composing.isNotEmpty()) connection()?.finishComposingText()
        clearLocal()
    }

    fun paste() = run {
        finishWord()
        selection.acceptUnknownUpdate()
        connection()?.performContextMenuAction(android.R.id.paste)
    }

    fun copy(): Boolean {
        if (policy.password) return false
        val editor = connection() ?: return false
        if (editor.getSelectedText(0).isNullOrEmpty()) return false
        return editor.performContextMenuAction(android.R.id.copy)
    }
}
