package com.ratskey.v2.test

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.SurroundingText
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.ime.DictionaryWordOffer
import com.ratskey.v2.ime.RecognitionCache
import com.ratskey.v2.ime.TypingSession
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.KeyTap
import com.ratskey.v2.ui.TouchBatch

/** Models an editor that consumes every commit immediately and retains no readable document. */
internal object RawEditorAudit {
    fun run(context: Context) {
        val layouts = LayoutRepository(context)
        val language = layouts.language("en")
        val keyboard = layouts.build(language.layout, 1080, 140)
        val cache = RecognitionCache(DictionaryRepository(context))
        try {
            for (type in listOf(InputType.TYPE_NULL,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                0x0000000f)) {
                val writes = mutableListOf<String>()
                val keyEvents = mutableListOf<Pair<Int, Int>>()
                var acceptCommit = true
                val editorActions = mutableListOf<Int>()
                val connection = object : BaseInputConnection(View(context), false) {
                    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                        check(newCursorPosition == 1)
                        writes += text.toString()
                        return acceptCommit
                    }

                    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
                        error("Raw editor cannot compose")
                    override fun finishComposingText(): Boolean = error("Raw editor cannot finish composition")
                    override fun setComposingRegion(start: Int, end: Int): Boolean = error("Raw editor cannot compose")
                    override fun getSelectedText(flags: Int): CharSequence? = error("Must not read selection")
                    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = error("Must not read before cursor")
                    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = error("Must not read after cursor")
                    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? =
                        error("Must not read surrounding text")
                    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? =
                        error("Must not extract text")
                    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                        error("Must not assume word boundaries")
                    override fun performEditorAction(actionCode: Int): Boolean = error("Raw Enter must be a key event")
                    override fun performContextMenuAction(id: Int): Boolean {
                        editorActions += id
                        return true
                    }
                    override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = error("Must not request cursor updates")
                    override fun sendKeyEvent(event: KeyEvent): Boolean {
                        keyEvents += event.keyCode to event.action
                        return true
                    }
                }
                val preferences = object : AdaptiveWordPreferences {
                    override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> =
                        error("Raw editor cannot rank candidates")
                    override fun record(language: String, word: String, explicit: Boolean) =
                        error("Raw editor cannot learn")
                }
                var attached = true
                val session = TypingSession({ connection.takeIf { attached } }, cache, object : TypingSession.Observer {
                    override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) {
                        check(words.isEmpty() && typedWord == null) { "Raw editor exposes a candidate" }
                    }
                    override fun autoCapitalize(enabled: Boolean) { check(!enabled) }
                }, preferences)
                val info = EditorInfo().apply {
                    inputType = type
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    initialSelStart = -1
                    initialSelEnd = -1
                }
                fun press(code: Int) {
                    val key = keyboard.keys.firstOrNull { it.spec.code == code } ?: keyboard.keys.first().let {
                        it.copy(spec = it.spec.copy(codes = listOf(code)))
                    }
                    session.batch(TouchBatch(listOf(KeyTap(key, false, null)), emptyList(), false))
                }
                session.updateTypingPreferences(TypingPreferences(rawLiteralMode = true))
                session.begin(info, language)
                for (char in "a  b") press(char.code)
                session.explicitText("é界")
                session.insertAlternate("!")
                session.punctuation('?')
                check(writes == listOf("a", " ", " ", "b", "é界", "!", "?")) { writes.toString() }
                check(!session.beginTrackpad())
                session.deleteWord(true)
                check(!session.copy())
                session.paste()
                check(editorActions == listOf(android.R.id.paste))
                check(!session.insertSymbol("🦝"))
                press(-5)
                press(10)
                press(-111)
                session.updateSelection(0, 0, 0, 0, -1, -1)
                press(-112)
                session.updateSelection(0, 0, 1, 1, -1, -1)
                check(keyEvents == listOf(KeyEvent.KEYCODE_DEL to KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_DEL to KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_ENTER to KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_ENTER to KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_DPAD_LEFT to KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT to KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_DPAD_RIGHT to KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_DPAD_RIGHT to KeyEvent.ACTION_UP))
                // A rejected commit is not proof that retransmission is safe; no blind key fallback.
                acceptCommit = false
                press('x'.code)
                check(writes.last() == "x" && writes.count { it == "x" } == 1 && keyEvents.size == 8)
                session.updateSelection(0, 0, 1, 1, -1, -1)
                val snapshot = Triple(writes.toList(), keyEvents.toList(), editorActions.toList())
                fun tryDetachedActions() {
                    press('x'.code)
                    press(32)
                    press(-5)
                    press(10)
                    session.explicitText("detached")
                    session.insertAlternate("!")
                    session.punctuation('.')
                    session.deleteWord(false)
                    check(!session.beginTrackpad())
                    check(!session.paste())
                    check(!session.copy())
                }
                attached = false
                tryDetachedActions()
                attached = true
                session.end()
                tryDetachedActions()
                check(snapshot == Triple(writes.toList(), keyEvents.toList(), editorActions.toList())) {
                    "Disconnected or ended session emitted input"
                }
            }
        } finally {
            cache.close()
        }
    }
}
