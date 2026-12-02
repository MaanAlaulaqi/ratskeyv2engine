package com.ratskey.v2.test

import android.content.Context
import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import com.ratskey.engine.KeyGeometry
import com.ratskey.engine.KeyboardGeometry
import com.ratskey.engine.TraceBuilder
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.AdaptiveWordPreferences
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.ime.RecognitionCache
import com.ratskey.v2.ime.SearchQueryConnection
import com.ratskey.v2.ime.TypingSession
import com.ratskey.v2.ime.DictionaryWordOffer
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.TouchBatch

/** Real engine, detached editor and an injected feedback spy; no persistent user data touched. */
internal object AdaptiveRankingAudit {
    private class Feedback : AdaptiveWordPreferences {
        val records = mutableListOf<Triple<String, String, Boolean>>()
        var rankCalls = 0
        override var resetRevision = 0L
        var hasPreferences = true
        override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> {
            rankCalls++
            return if (hasPreferences) candidates.reversed() else candidates
        }
        override fun record(language: String, word: String, explicit: Boolean) {
            records += Triple(language, word, explicit)
        }
    }

    fun run(context: Context) {
        val preferences = context.getSharedPreferences("adaptive-ranking-audit", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        try {
            check(TypingPreferences.read(preferences).adaptiveWordRanking)
            preferences.edit().putBoolean(TypingPreferences.ADAPTIVE_RANKING_KEY, false)
                .putLong(TypingPreferences.ADAPTIVE_RESET_REVISION_KEY, 7L).commit()
            val written = TypingPreferences.read(preferences)
            check(!written.adaptiveWordRanking && written.adaptiveResetRevision == 7L)
        } finally {
            preferences.edit().clear().commit()
        }
        val language = LayoutRepository(context).language("en")
        val geometry = KeyboardGeometry(
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").flatMapIndexed { row, chars ->
                chars.mapIndexed { col, letter ->
                    KeyGeometry(letter, col * 50, row * 50, 50, 50, col == 0,
                        col == chars.lastIndex, row == 0, row == 2)
                }
            }
        )
        fun trace(tag: Int, start: Long, end: Long, letters: String, xOffset: Int = 0) =
            TraceBuilder(tag, start, geometry).let { builder ->
                letters.forEachIndexed { i, letter ->
                    val key = geometry.key(letter)!!
                    builder.acquire(
                        (key.x + key.width / 2 + if (i == letters.lastIndex) xOffset else 0).toFloat(),
                        (key.y + key.height / 2).toFloat(),
                        start + (end - start) * i / maxOf(1, letters.lastIndex),
                        false,
                    )
                }
                builder.finish(end)
            }
        val input = listOf(trace(1, 100, 400, "cr", 30), trace(2, 140, 250, "a"))
        val batch = TouchBatch(emptyList(), input, true)
        val cache = RecognitionCache(DictionaryRepository(context))
        cache.warm(language)
        val timeout = SystemClock.uptimeMillis() + 10_000
        while (cache.ready(language) == null && SystemClock.uptimeMillis() < timeout)
            SystemClock.sleep(20)
        val raw = cache.ready(language)?.analyze(input)?.candidates ?: error("Dictionary not ready")
        check(raw.size >= 2) { "Adaptive audit requires ambiguous recognition" }
        val feedback = Feedback()
        var visible = emptyList<WordCandidate>()
        var saveOffer: String? = null
        val observer = object : TypingSession.Observer {
            override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) {
                visible = words
                saveOffer = typedWord?.word
            }
            override fun autoCapitalize(enabled: Boolean) = Unit
        }
        lateinit var session: TypingSession
        lateinit var connection: InputConnection
        var edit: SearchQueryConnection? = null
        session = TypingSession({ connection }, cache, observer, feedback)
        session.setGeometry(geometry)

        fun info(type: Int = InputType.TYPE_CLASS_TEXT, options: Int = 0, cursor: Int = 0) =
            EditorInfo().apply {
                packageName = "com.ratskey.v2.audit"
                fieldId = 1
                inputType = type
                imeOptions = options
                initialSelStart = cursor
                initialSelEnd = cursor
            }
        fun reset(editor: EditorInfo = info(), wrap: (InputConnection) -> InputConnection = { it }) {
            edit?.close()
            edit = SearchQueryConnection(context, onChanged = { old, new ->
                session.updateSelection(old.selectionStart, old.selectionEnd,
                    new.selectionStart, new.selectionEnd, new.composingStart, new.composingEnd)
            })
            connection = wrap(edit!!)
            session.begin(editor, language)
            feedback.records.clear()
            feedback.rankCalls = 0
            feedback.hasPreferences = true
            session.updateAdaptiveRankingEnabled(true)
        }
        fun swipe() {
            session.batch(batch)
            edit!!.flushChanges()
        }
        fun space() {
            session.punctuation(' ')
            edit!!.flushChanges()
        }

        try {
            reset()
            swipe()
            check(visible == raw.reversed() && edit!!.text == visible.first().word) {
                "Eligible host swipe should display and compose the adaptive first candidate"
            }
            check(feedback.records.isEmpty()) { "Displayed word learned before acceptance" }
            val alternative = visible[1].word
            session.choose(visible[1])
            edit!!.flushChanges()
            check(edit!!.text == alternative && feedback.records.isEmpty())
            space()
            space()
            check(feedback.records == listOf(Triple("en", alternative, true))) {
                "Explicit acceptance not exactly once: ${feedback.records}"
            }

            reset()
            swipe()
            val first = edit!!.text
            swipe()
            check(feedback.records == listOf(Triple("en", first, false))) {
                "Next swipe should finalize the previous ordinary choice once"
            }
            session.deleteKey()
            space()
            check(feedback.records == listOf(Triple("en", first, false))) { "Deleted swipe learned" }

            reset()
            swipe()
            session.updateAdaptiveRankingEnabled(false)
            check(visible == raw) { "Disabling should restore raw ordering" }
            space()
            swipe()
            check(visible == raw)
            space()
            check(feedback.records.isEmpty()) { "Learning disabled but feedback emitted" }

            for ((type, options) in listOf(
                InputType.TYPE_CLASS_TEXT to EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) to 0,
                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) to 0,
                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) to 0,
                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) to 0,
            )) {
                reset(info(type, options))
                swipe()
                space()
                check(feedback.rankCalls == 0 && feedback.records.isEmpty()) {
                    "Protected editor accessed adaptive preferences"
                }
            }

            reset()
            swipe()
            val cursor = edit!!.text.length
            check(session.resume(info(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, cursor = cursor), language))
            check(visible.isEmpty()) { "Protected restart retained previous suggestion strip" }
            space()
            check(feedback.records.isEmpty()) { "Pending normal word crossed private restart" }

            reset()
            swipe()
            check(session.resume(info(cursor = edit!!.text.length), language))
            space()
            check(feedback.records.isEmpty()) { "Restarted composition generated feedback" }

            reset()
            session.explicitText("zzqxzzqx")
            space()
            check(saveOffer == "zzqxzzqx") { "Fixture should expose existing explicit save offer" }
            check(session.resume(info(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
                cursor = edit!!.text.length), language))
            check(saveOffer == null && visible.isEmpty()) { "Protected resume retained save offer" }

            reset()
            swipe()
            val composedBeforeReset = edit!!.text
            feedback.resetRevision++
            feedback.hasPreferences = false
            session.updateTypingPreferences(TypingPreferences(adaptiveResetRevision = feedback.resetRevision))
            check(visible == raw && edit!!.text == composedBeforeReset) {
                "Reset must immediately restore raw ordering without replacing current editor text"
            }
            space()
            check(feedback.records.isEmpty()) { "Pre-reset pending word was learned" }
            swipe()
            val newWord = visible.first().word
            space()
            check(feedback.records == listOf(Triple("en", newWord, false))) {
                "Fresh post-reset swipes should still learn once"
            }

            reset()
            swipe()
            feedback.resetRevision++ // Simulate store reset before IME preference delivery.
            space()
            check(feedback.records.isEmpty()) { "Stale acceptance crossed reset generation" }

            reset(wrap = { inputConnection ->
                object : InputConnectionWrapper(inputConnection, false) {
                    override fun setComposingText(text: CharSequence?, newCursorPosition: Int) = false
                }
            })
            swipe()
            space()
            check(feedback.records.isEmpty()) { "Failed composition generated feedback" }

            reset(wrap = { inputConnection ->
                object : InputConnectionWrapper(inputConnection, false) {
                    override fun finishComposingText() = false
                }
            })
            swipe()
            space()
            check(feedback.records.isEmpty()) { "Failed finalization generated feedback" }

            reset()
            swipe()
            connection.setComposingText("unexpected", 1)
            space()
            check(feedback.records.isEmpty()) { "Externally changed word generated feedback" }

            reset()
            swipe()
            session.end()
            space()
            check(feedback.records.isEmpty()) { "Disposed composition generated feedback" }
        } finally {
            session.end()
            edit?.close()
            cache.close()
        }
    }
}
