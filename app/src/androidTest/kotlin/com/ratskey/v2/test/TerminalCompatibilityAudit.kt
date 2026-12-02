package com.ratskey.v2.test

import android.content.Context
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import com.ratskey.engine.KeyGeometry
import com.ratskey.engine.KeyboardGeometry
import com.ratskey.engine.TraceBuilder
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.ime.DictionaryWordOffer
import com.ratskey.v2.ime.RecognitionCache
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.ime.TypingSession
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.TouchBatch

/** Real recognizer against a terminal-like composition buffer, without application-package rules. */
internal object TerminalCompatibilityAudit {
    fun run(context: Context) {
        val language = LayoutRepository(context).language("en")
        val geometry = KeyboardGeometry(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            .flatMapIndexed { row, chars ->
                chars.mapIndexed { col, letter ->
                    KeyGeometry(letter, col * 50, row * 50, 50, 50, col == 0,
                        col == chars.lastIndex, row == 0, row == 2)
                }
            })
        fun trace(tag: Int, start: Long, end: Long, letters: String, lastOffset: Int = 0) =
            TraceBuilder(tag, start, geometry).let { builder ->
                letters.forEachIndexed { i, letter ->
                    val key = checkNotNull(geometry.key(letter))
                    builder.acquire((key.x + key.width / 2 + if (i == letters.lastIndex) lastOffset else 0).toFloat(),
                        (key.y + key.height / 2).toFloat(), start + (end - start) * i / maxOf(1, letters.lastIndex), false)
                }
                builder.finish(end)
            }
        val input = listOf(trace(1, 100, 400, "cr", 30), trace(2, 140, 250, "a"))
        val swipe = TouchBatch(emptyList(), input, true)
        val cache = RecognitionCache(DictionaryRepository(context))
        cache.warm(language)
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (cache.ready(language) == null && SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(20)
        val expected = checkNotNull(cache.ready(language)).analyze(input).candidates
        check(expected.size >= 2)
        try {
            for (type in listOf(InputType.TYPE_NULL,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
                val delivered = StringBuilder()
                var composing = ""
                var finalized = 0
                var exposeHistory = false
                val deletes = mutableListOf<Pair<Int, Int>>()
                val editor = object : BaseInputConnection(View(context), false) {
                    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                        composing = text.toString()
                        return true
                    }
                    override fun finishComposingText(): Boolean {
                        if (composing.isNotEmpty()) {
                            delivered.append(composing)
                            composing = ""
                            finalized++
                        }
                        return true
                    }
                    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                        composing = "" // commit replaces the pending composing span
                        delivered.append(text)
                        return true
                    }
                    override fun getSelectedText(flags: Int): CharSequence? = null
                    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence =
                        (if (exposeHistory) delivered.toString() + composing else composing).takeLast(n)
                    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
                    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                        check(beforeLength <= delivered.length && afterLength == 0)
                        deletes += beforeLength to afterLength
                        delivered.delete(delivered.length - beforeLength, delivered.length)
                        return true
                    }
                }
                var visible = emptyList<WordCandidate>()
                var offer: DictionaryWordOffer? = null
                val learning = object : AdaptiveWordPreferences {
                    override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> =
                        error("Unclassified editor must not adapt rankings")
                    override fun record(language: String, word: String, explicit: Boolean) =
                        error("Unclassified editor must not learn")
                }
                val session = TypingSession({ editor }, cache, object : TypingSession.Observer {
                    override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) {
                        visible = words
                        offer = typedWord
                    }
                    override fun autoCapitalize(enabled: Boolean) = Unit
                }, learning)
                val info = EditorInfo().apply {
                    inputType = type
                    initialSelStart = 0
                    initialSelEnd = 0
                }
                session.setGeometry(geometry)
                session.begin(info, language)
                check(session.matchesEditor(info))
                session.batch(swipe)
                check(composing == expected.first().word && delivered.isEmpty())
                check(visible == expected && offer == null)
                val chosen = visible[1].word
                session.choose(visible[1])
                check(composing == chosen && delivered.isEmpty())
                session.punctuation(' ')
                check(delivered.toString() == "$chosen " && composing.isEmpty() && finalized == 1)
                session.batch(swipe)
                check(composing == expected.first().word)
                session.deleteWord(false)
                check(delivered.toString() == "$chosen " && composing.isEmpty())
                check(deletes.isEmpty()) // pending composition cleared before terminal drains it
                // An editor unable to expose already committed input cannot safely word-delete it.
                session.deleteWord(false)
                check(delivered.toString() == "$chosen " && deletes.isEmpty())
                exposeHistory = true
                session.deleteWord(false)
                check(delivered.isEmpty() && deletes.last() == (chosen.length + 1 to 0))
                exposeHistory = false
                check(offer == null)

                // Transition with a pending swipe: finish exactly once, then strict literal input.
                session.batch(swipe)
                val pending = composing
                val before = delivered.toString()
                val finishCount = finalized
                session.updateTypingPreferences(TypingPreferences(rawLiteralMode = true))
                check(composing.isEmpty() && delivered.toString() == before + pending && finalized == finishCount + 1)
                session.explicitText("!")
                check(delivered.toString() == before + pending + "!")
                session.updateTypingPreferences(TypingPreferences(rawLiteralMode = false))
                session.batch(swipe)
                check(composing == expected.first().word && delivered.toString() == before + pending + "!")
                check(offer == null)
                session.end()
                check(!session.matchesEditor(info))
            }

            var accepted = true
            val actions = mutableListOf<Int>()
            val callbacks = mutableListOf<Int>()
            val controls = mutableListOf<Int>()
            val search = object : BaseInputConnection(View(context), false) {
                override fun performEditorAction(actionCode: Int): Boolean {
                    actions += actionCode
                    return accepted
                }
                override fun sendKeyEvent(event: android.view.KeyEvent): Boolean {
                    controls += event.keyCode
                    return true
                }
            }
            val session = TypingSession({ search }, cache, object : TypingSession.Observer {
                override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) = Unit
                override fun autoCapitalize(enabled: Boolean) = Unit
                override fun editorActionPerformed(action: Int) { callbacks += action }
            })
            val searchInfo = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                initialSelStart = 0
                initialSelEnd = 0
            }
            val layout = LayoutRepository(context).build(language.layout, 1080, 140)
            val enter = layout.keys.first { it.spec.code == 10 }
            val pressSearch = TouchBatch(listOf(com.ratskey.v2.ui.KeyTap(enter, false, null)), emptyList(), false)
            session.begin(searchInfo, language)
            session.batch(pressSearch)
            check(actions == listOf(EditorInfo.IME_ACTION_SEARCH) &&
                callbacks == listOf(EditorInfo.IME_ACTION_SEARCH) && controls.isEmpty())
            accepted = false
            session.batch(pressSearch)
            check(actions.size == 2 && callbacks.size == 1 &&
                controls == listOf(android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_ENTER))
            session.end()
            session.batch(pressSearch)
            check(actions.size == 2 && callbacks.size == 1 && controls.size == 2)
            accepted = true
            session.begin(searchInfo, language)
            check(session.matchesEditor(searchInfo))
            session.batch(pressSearch)
            check(actions.size == 3 && callbacks.size == 2 && controls.size == 2)
            session.end()
        } finally {
            cache.close()
        }
    }
}
