package com.ratskey.v2.test

import android.app.Instrumentation
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import com.ratskey.engine.TraceBuilder
import com.ratskey.engine.WordCandidate
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.ime.DictionarySaveResult
import com.ratskey.v2.ime.DictionaryWordOffer
import com.ratskey.v2.ime.RecognitionCache
import com.ratskey.v2.ime.SearchQueryConnection
import com.ratskey.v2.ime.TypingSession
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.KeyTap
import com.ratskey.v2.ui.TouchBatch

/** Uses a dedicated preference file and no system user dictionary. */
internal object DictionarySaveAudit {
    private class FailureSwitch(private val delegate: SharedPreferences) : SharedPreferences by delegate {
        @Volatile var fail = false
        override fun edit(): SharedPreferences.Editor {
            val original = delegate.edit()
            return object : SharedPreferences.Editor by original {
                override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
                    original.putStringSet(key, values)
                    return this
                }
                override fun commit(): Boolean = !fail && original.commit()
            }
        }
    }

    fun run(instrumentation: Instrumentation) {
        val context = instrumentation.targetContext
        val persisted = context.getSharedPreferences("dictionary-save-audit", Context.MODE_PRIVATE)
        persisted.edit().clear().commit()
        val preferences = FailureSwitch(persisted)
        val layouts = LayoutRepository(context)
        val language = layouts.language("en")
        val french = layouts.language("fr")
        val repository = DictionaryRepository(context, preferences, useSystemDictionary = false)
        val cache = RecognitionCache(repository)
        val layout = layouts.build(language.alpha, 1080, 140)
        val geometry = layout.geometry
        lateinit var session: TypingSession
        var edit: SearchQueryConnection? = null
        var connection: InputConnection? = null
        var visible = emptyList<WordCandidate>()
        var offer: DictionaryWordOffer? = null
        val results = java.util.concurrent.CopyOnWriteArrayList<DictionarySaveResult>()
        val observer = object : TypingSession.Observer {
            override fun candidates(words: List<WordCandidate>, typedWord: DictionaryWordOffer?) {
                visible = words
                offer = typedWord
            }
            override fun autoCapitalize(enabled: Boolean) = Unit
            override fun dictionarySaveResult(result: DictionarySaveResult) { results += result }
        }
        fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)
        fun await(label: String, condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (!condition() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(20)
            check(condition()) { label }
        }
        fun reset(info: EditorInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        }, lang: com.ratskey.v2.layout.Language = language,
            wrap: (InputConnection) -> InputConnection = { it }) {
            edit?.close()
            edit = SearchQueryConnection(context, onChanged = { old, new ->
                session.updateSelection(old.selectionStart, old.selectionEnd, new.selectionStart,
                    new.selectionEnd, new.composingStart, new.composingEnd)
            })
            connection = wrap(checkNotNull(edit))
            session.begin(info, lang)
            session.setGeometry(if (lang.code == "en") geometry else layouts.build(lang.alpha, 1080, 140).geometry)
            results.clear()
        }
        fun typed(word: String) {
            session.explicitText(word)
            edit!!.flushChanges()
        }
        fun save() {
            val current = checkNotNull(offer)
            session.saveTypedWord(current)
            edit!!.flushChanges()
        }
        try {
            main {
                session = TypingSession({ connection }, cache, observer)
                reset()
                typed("Qzxq")
                check(offer == null) { "Offer exposed before the dictionary was ready" }
            }
            cache.warm(language)
            await("English dictionary did not load") { cache.ready(language) != null }
            main {
                session.refreshDictionaryOffer()
                val stale = checkNotNull(offer)
                check(stale.word == "Qzxq")
                typed("z")
                check(offer?.word == "Qzxqz" && offer != stale)
                session.saveTypedWord(stale)
                check(edit!!.text == "Qzxqz" && results.isEmpty())
                save()
                check(edit!!.text == "Qzxqz")
            }
            await("Explicit word did not persist and refresh") { results.lastOrNull() == DictionarySaveResult.SAVED }
            check(persisted.getStringSet("en", emptySet()) == setOf("Qzxqz"))
            check(cache.ready(language)?.containsWord("QZXQZ") == true)
            main {
                reset()
                typed("CAT")
                check(offer == null) { "Known dictionary word offered as new" }
                reset()
                typed("qzxqz")
                check(offer == null) { "Case-equivalent personal word offered as new" }
            }

            // Find a real manual-key correction fixture (non-explicit physical tap traces).
            fun taps(word: String): List<KeyTap> = word.mapIndexed { index, letter ->
                val key = layout.keys.first { it.spec.code == letter.code }
                val bounds = key.geometry
                val start = 100L + index * 100L
                val trace = TraceBuilder(index, start, geometry).apply {
                    acquire(bounds.x + bounds.width / 2f, bounds.y + bounds.height / 2f, start, false)
                }.finish(start + 25)
                KeyTap(key, false, trace)
            }
            val engine = checkNotNull(cache.ready(language))
            val correction = listOf("teh", "adn", "cta", "catt", "helo", "kat", "raq", "thw", "tge", "wrod")
                .asSequence().filterNot(engine::containsWord).mapNotNull { word ->
                    val entries = taps(word)
                    val top = engine.correct(entries.mapNotNull { it.trace }, geometry, word).candidates.firstOrNull()
                    if (top != null && top.word != word) Triple(word, top.word, entries) else null
                }.firstOrNull() ?: error("No deterministic typed-correction fixture")
            main {
                reset()
                correction.third.forEach { tap ->
                    session.batch(TouchBatch(listOf(tap), listOfNotNull(tap.trace), false))
                }
                edit!!.flushChanges()
                check(offer?.word == correction.first)
                session.punctuation(' ')
                edit!!.flushChanges()
                check(edit!!.text == correction.second + " ") { "Fixture did not autocorrect as expected" }
                check(offer?.word == correction.first)
                save()
                check(edit!!.text == correction.first + " ") { "Plus did not restore literal spelling" }
            }
            await("Corrected literal did not save") { results.lastOrNull() == DictionarySaveResult.SAVED }
            check(correction.first in persisted.getStringSet("en", emptySet()).orEmpty())
            check(correction.second !in persisted.getStringSet("en", emptySet()).orEmpty())

            // Completed manual correction must not delete already-visible text if commit is rejected.
            var rejectCommit = false
            var rejectRegion = false
            for (rejectComposingRegion in listOf(false, true)) main {
                rejectCommit = false
                rejectRegion = false
                reset(wrap = { base ->
                    object : InputConnectionWrapper(base, false) {
                        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                            !rejectCommit && super.commitText(text, newCursorPosition)
                        override fun setComposingRegion(start: Int, end: Int): Boolean =
                            !rejectRegion && super.setComposingRegion(start, end)
                    }
                })
                correction.third.forEach { tap ->
                    session.batch(TouchBatch(listOf(tap), listOfNotNull(tap.trace), false))
                }
                session.punctuation(' ')
                edit!!.flushChanges()
                val before = edit!!.text
                check(visible.isNotEmpty()) { "No completed correction candidates" }
                rejectCommit = !rejectComposingRegion
                rejectRegion = rejectComposingRegion
                session.choose(visible.first())
                edit!!.flushChanges()
                check(edit!!.text == before) { "Rejected completed correction altered existing text" }
            }

            val accented = "QzxCafe\u0301zz"
            main {
                reset()
                typed(accented)
                check(offer?.word == accented)
                save()
            }
            await("Accented personal word did not save") { results.lastOrNull() == DictionarySaveResult.SAVED }
            check(accented in persisted.getStringSet("en", emptySet()).orEmpty())
            main {
                reset()
                typed("qzxcafézz")
                check(offer == null) { "Canonical composed/decomposed duplicate detected as new" }
            }

            cache.warm(french)
            await("French dictionary did not load") { cache.ready(french) != null }
            main {
                reset(lang = french)
                typed("Qzxqz")
                check(offer?.word == "Qzxqz") { "Personal dictionary entry leaked to another language" }
                for ((type, options) in listOf(
                    InputType.TYPE_CLASS_TEXT to EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
                    (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) to 0,
                    (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) to 0,
                    (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) to 0,
                    (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) to 0,
                )) {
                    reset(EditorInfo().apply {
                        inputType = type
                        imeOptions = options
                        initialSelStart = 0
                        initialSelEnd = 0
                    })
                    typed("Qzxprivate")
                    session.punctuation(' ')
                    check(offer == null) { "Private/address field exposed a save offer" }
                }
            }

            // Same text under a different cursor must not validate an obsolete absolute range.
            main {
                reset()
                edit!!.commitText("Qzxsame ", 1)
                edit!!.flushChanges()
                typed("Qzxsame")
                val stalePosition = checkNotNull(offer)
                check(edit!!.text == "Qzxsame Qzxsame")
                edit!!.setSelection(7, 7) // deliberately don't deliver the cursor update yet
                session.saveTypedWord(stalePosition)
                check(edit!!.text == "Qzxsame Qzxsame" && results.isEmpty())
            }
            check("Qzxsame" !in persisted.getStringSet("en", emptySet()).orEmpty())

            main {
                val privateInfo = EditorInfo().apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    initialSelStart = 0
                    initialSelEnd = 0
                }
                reset(privateInfo)
                typed("Qzxprivate")
                check(offer == null)
                val cursor = edit!!.text.length
                check(session.resume(EditorInfo().apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    initialSelStart = cursor
                    initialSelEnd = cursor
                }, language))
                typed("z")
                check(offer?.word != "Qzxprivatez") { "Private composing text was reused after policy change" }
            }

            // A failed durable write must not report success; retry the exact preserved literal.
            main {
                reset()
                preferences.fail = true
                typed("Qzxfail")
                save()
            }
            await("Failed save status was not reported") { results.lastOrNull() == DictionarySaveResult.FAILED }
            check("Qzxfail" !in persisted.getStringSet("en", emptySet()).orEmpty())
            main {
                check(offer?.word == "Qzxfail" && edit!!.text == "Qzxfail") { "Failed save could not be retried" }
                preferences.fail = false
                save()
            }
            await("Retry did not persist") { results.lastOrNull() == DictionarySaveResult.SAVED }
            check("Qzxfail" in persisted.getStringSet("en", emptySet()).orEmpty())

            // Reopen independent dictionary repository/cache to verify storage, not just UI state.
            val reopened = DictionaryRepository(context, persisted, useSystemDictionary = false)
            check(reopened.engine(language).containsWord("qzxqz"))
            val swipeWord = "Qzxqz"
            val swipeTrace = TraceBuilder(1, 100L, geometry).apply {
                swipeWord.lowercase().forEachIndexed { index, letter ->
                    val key = geometry.key(letter)!!
                    acquire(key.x + key.width / 2f, key.y + key.height / 2f, 100L + index * 100L, false)
                }
            }.finish(550L)
            check(reopened.engine(language).analyze(listOf(swipeTrace)).candidates.any { it.word == swipeWord }) {
                "Saved personal word was not recognizable in a subsequent swipe"
            }
        } finally {
            main { session.end(); edit?.close() }
            cache.close()
            persisted.edit().clear().commit()
        }
    }
}
