package com.ratskey.v2.test

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.ime.FormattingOptions
import com.ratskey.v2.ime.RecognitionCache
import com.ratskey.v2.ime.TypingPreferences
import com.ratskey.v2.ime.TypingSession
import com.ratskey.v2.ime.DictionaryWordOffer
import com.ratskey.v2.layout.LayoutRepository
import android.view.inputmethod.ExtractedTextRequest
import com.ratskey.v2.ime.SearchQueryConnection

/** Invoke on the main thread from the dedicated instrumentation runner. */
internal object SearchQueryAudit {
    fun run(context: Context) {
        val changes = mutableListOf<String>()
        val query = SearchQueryConnection(context, onChanged = { _, after -> changes.add(after.text) })
        check(query.setComposingText("smil", 1))
        check(query.setComposingText("smile", 1))
        check(query.finishComposingText())
        query.flushChanges()
        check(query.text == "smile")
        check(changes == listOf("smile"))
        check(query.setSelection(0, 5))
        check(query.commitText("cat", 1))
        check(query.text == "cat")
        query.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        check(query.text == "ca")
        check(query.commitText("🐈", 1))
        query.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        check(query.text == "ca")
        val extracted = query.getExtractedText(ExtractedTextRequest(), 0) ?: error("Missing local snapshot")
        check(extracted.text.toString() == "ca")
        check(extracted.selectionStart == 2)
        check(!query.performContextMenuAction(android.R.id.paste))
        query.close()
        check(query.text.isEmpty())
        check(query.getExtractedText(ExtractedTextRequest(), 0) == null)
        val count = changes.size
        query.flushChanges()
        check(changes.size == count)
        verifySessionIsolation(context)
    }

    private fun verifySessionIsolation(context: Context) {
        val language = LayoutRepository(context).language("en")
        val geometry = LayoutRepository(context).build(language.alpha, 1080, 140).geometry
        val cache = RecognitionCache(DictionaryRepository(context))
        val observer = object : TypingSession.Observer {
            override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) = Unit
            override fun autoCapitalize(enabled: Boolean) = Unit
        }
        val hostConnection = SearchQueryConnection(context)
        val queryConnection = SearchQueryConnection(context)
        val host = TypingSession({ hostConnection }, cache, observer)
        val query = TypingSession({ queryConnection }, cache, observer)
        fun editor(password: Boolean = false) = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                if (password) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            initialSelStart = 0
            initialSelEnd = 0
        }
        try {
            host.begin(editor(), language)
            host.setGeometry(geometry)
            host.updateTypingPreferences(TypingPreferences(normal = FormattingOptions(spaceAfterPunctuation = true)))
            host.explicitText("before")
            check(hostConnection.snapshot().composingStart == 0)
            check(host.insertSymbol("漢"))
            check(hostConnection.snapshot().composingStart == -1)
            check(host.insertSymbol("字"))
            check(hostConnection.text == "before漢字")
            host.punctuation('.')
            check(host.insertSymbol("🐈"))
            check(host.insertSymbol("🙂"))
            check(hostConnection.text == "before漢字. 🐈🙂")

            query.begin(editor(), language)
            query.setGeometry(geometry)
            query.explicitText("smile")
            check(query.beginTrackpad())
            check(query.moveTrackpad(-24f, 0f, 1f))
            check(queryConnection.snapshot().selectionStart == 3)
            query.selectTrackpad(true)
            check(query.moveTrackpad(-24f, 0f, 1f))
            query.endTrackpad()
            check(queryConnection.snapshot().selectionStart == 1)
            check(queryConnection.snapshot().selectionEnd == 3)
            query.insertAlternate("X")
            check(queryConnection.text == "sXle")
            check(hostConnection.text == "before漢字. 🐈🙂")
            query.end()

            host.begin(editor(password = true), language)
            check(!host.insertSymbol("🙂"))
            check(hostConnection.text == "before漢字. 🐈🙂")
            host.end()
            check(!host.insertSymbol("🙂"))
        } finally {
            queryConnection.close()
            hostConnection.close()
            cache.close()
        }
    }
}
