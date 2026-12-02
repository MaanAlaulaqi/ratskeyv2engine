package com.ratskey.v2.test

import android.content.Context
import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import com.ratskey.engine.AdaptiveWordModel
import com.ratskey.engine.AdaptiveWordRanker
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
import com.ratskey.v2.layout.KeySpec
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.KeyTap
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

    fun run(context: Context): String {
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
        // Report matching and ranking costs independently: engine timing uses the real loaded
        // English lexicon; the ranker exercises a fully populated, maximum-sized model.
        val now = System.currentTimeMillis()
        val model = AdaptiveWordModel()
        fun sampleWord(index: Int): String =
            "fixture" + (0..3).joinToString("") { place ->
                ('a'.code + ((index / intArrayOf(1, 26, 676, 17576)[place]) % 26)).toChar().toString()
            }
        val vocabulary = (0 until AdaptiveWordModel.MAX_ENTRIES).map(::sampleWord)
        vocabulary.forEach { model.record("en", it, true, now) }
        val candidates = vocabulary.take(16).mapIndexed { i, word -> WordCandidate(word, 1_000_000 - i * 1000, i) }
        repeat(3) { model.record("en", candidates.last().word, true, now) }
        check(AdaptiveWordRanker.rank(candidates, "en", model, now).first() == candidates.last())
        val empty = AdaptiveWordModel()
        fun measure(warmup: Int, samples: Int, block: () -> Unit): String {
            repeat(warmup) { block() }
            val values = LongArray(samples) {
                val start = System.nanoTime()
                block()
                System.nanoTime() - start
            }.sorted()
            return String.format(java.util.Locale.ROOT, "p50=%.3f ms p95=%.3f ms",
                values[samples / 2] / 1e6, values[(samples * 95 / 100).coerceAtMost(samples - 1)] / 1e6)
        }
        val engineCost = measure(5, 30) { check(cache.ready(language)!!.analyze(input).candidates == raw) }
        val emptyCost = measure(50, 500) { check(AdaptiveWordRanker.rank(candidates, "en", empty, now) === candidates) }
        val fullCost = measure(50, 500) { check(AdaptiveWordRanker.rank(candidates, "en", model, now).first() == candidates.last()) }
        var next = AdaptiveWordModel.MAX_ENTRIES
        val recordCost = measure(5, 30) { model.record("en", sampleWord(next++), false, now) }
        check(model.entries().size == AdaptiveWordModel.MAX_ENTRIES)
        val benchmark = "MEASURE adaptive engine ($engineCost); 16 candidates empty model ($emptyCost); " +
            "full 4096-word model ($fullCost); new acceptance at capacity ($recordCost)"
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
            check(visible.isEmpty()) { "Rejected composition left actionable candidates" }
            space()
            check(feedback.records.isEmpty()) { "Failed composition generated feedback" }

            reset()
            swipe()
            val beforeHide = edit!!.text
            connection.finishComposingText()
            session.discardHiddenComposition()
            edit!!.flushChanges()
            check(visible.isEmpty())
            session.explicitText("x")
            edit!!.flushChanges()
            check(edit!!.text == beforeHide + "x") { "Temporary hide retained a stale composing prefix" }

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

            // Real ambiguous gesture, chosen alternative, committed word, unrelated following word.
            reset()
            swipe()
            val recalledWord = visible[1].word
            session.choose(visible[1])
            edit!!.flushChanges()
            space()
            check(visible.isEmpty()) { "Space unexpectedly recalled its preceding swipe" }
            swipe()
            space()
            val original = edit!!.text
            val trailing = original.substring(recalledWord.length)
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible == raw.reversed()) { "Moving cursor into committed swipe did not restore alternatives" }
            val revision = session.candidateRevision
            val replacement = visible.first { it.word != recalledWord }
            session.choose(replacement, revision)
            edit!!.flushChanges()
            check(edit!!.text == replacement.word + trailing) { "Recall altered surrounding text" }
            check(feedback.records.last() == Triple("en", replacement.word, true))
            val learnedCount = feedback.records.size
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible.contains(replacement))
            session.choose(replacement, revision) // stale chip
            check(edit!!.text == replacement.word + trailing && feedback.records.size == learnedCount)
            val another = visible.first { it.word != replacement.word }
            session.choose(another)
            edit!!.flushChanges()
            check(edit!!.text == another.word + trailing && feedback.records.size == learnedCount) {
                "Repeated correction should not repeatedly reinforce the same occurrence"
            }

            // Raw order and original alternatives restored even with learning disabled.
            reset()
            session.updateAdaptiveRankingEnabled(false)
            swipe()
            space()
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible == raw)
            session.choose(visible.first { it.word != raw.first().word })
            edit!!.flushChanges()
            check(feedback.records.isEmpty())

            reset()
            swipe()
            space()
            val committed = edit!!.text
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible.isNotEmpty())
            feedback.resetRevision++
            session.updateTypingPreferences(TypingPreferences(adaptiveResetRevision = feedback.resetRevision))
            check(visible.isEmpty())
            connection.setSelection(committed.length, committed.length)
            edit!!.flushChanges()
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible.isEmpty()) { "Reset retained old evaluations" }

            reset(info(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
            swipe()
            space()
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible.isEmpty() && feedback.records.isEmpty()) { "Private editor retained evaluation history" }

            // Trackpad restores only after settling, and only after collapsed selection.
            reset()
            swipe()
            space()
            check(session.beginTrackpad())
            check(session.edgeTrackpad(-2, 0))
            edit!!.flushChanges()
            check(visible.isEmpty())
            session.endTrackpad()
            check(visible.isNotEmpty()) { "Trackpad settling did not recall the prior word" }
            check(session.beginTrackpad())
            session.selectTrackpad(true)
            session.edgeTrackpad(-1, 0)
            edit!!.flushChanges()
            session.endTrackpad()
            check(visible.isEmpty()) { "Noncollapsed trackpad selection recalled a word" }

            // A raw cursor key at the field boundary has no acknowledgement; later text
            // mutation must not misinterpret the next normal selection callback as navigation.
            reset()
            swipe()
            space()
            connection.setSelection(0, 0)
            edit!!.flushChanges()
            check(visible.isNotEmpty())
            val nav = PositionedKey(KeySpec("", listOf(-111), 1.0, 0.0, emptySet(), false),
                geometry.key('a')!!)
            session.batch(TouchBatch(listOf(KeyTap(nav, false, null)), emptyList(), false))
            edit!!.flushChanges()
            check(visible.isEmpty())
            session.punctuation(' ')
            edit!!.flushChanges()
            check(visible.isEmpty()) { "Ordinary commit after boundary cursor key recalled an evaluation" }

            // Known UTF-16 insertion before a recorded occurrence shifts its absolute span;
            // inserting letter text into the interior invalidates that occurrence.
            reset()
            swipe()
            space()
            val rememberedWord = edit!!.text.trim()
            connection.setSelection(0, 0)
            edit!!.flushChanges()
            check(session.insertSymbol("🐈 "))
            edit!!.flushChanges()
            connection.setSelection(4, 4)
            edit!!.flushChanges()
            check(visible.isNotEmpty() && visible.any { it.word == rememberedWord })
            session.explicitText("x")
            space()
            connection.setSelection(4, 4)
            edit!!.flushChanges()
            check(visible.isEmpty()) { "Edited word still offered stale alternatives" }

            // Editor rejection preserves the original word and surrounding content.
            var rejectCommit = false
            reset(wrap = { inputConnection ->
                object : InputConnectionWrapper(inputConnection, false) {
                    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                        if (rejectCommit) false else super.commitText(text, newCursorPosition)
                }
            })
            swipe()
            space()
            val beforeRejection = edit!!.text
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            check(visible.isNotEmpty())
            val beforeFeedback = feedback.records.size
            rejectCommit = true
            session.choose(visible.first { it.word != beforeRejection.trim() })
            edit!!.flushChanges()
            check(edit!!.text == beforeRejection && feedback.records.size == beforeFeedback)

            // Reject selecting the proposed replacement range; no mutation or feedback.
            var rejectRange = false
            reset(wrap = { inputConnection ->
                object : InputConnectionWrapper(inputConnection, false) {
                    override fun setSelection(start: Int, end: Int): Boolean =
                        if (rejectRange && start != end) false else super.setSelection(start, end)
                }
            })
            swipe()
            space()
            val beforeRangeRejection = edit!!.text
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            val countBeforeRangeRejection = feedback.records.size
            rejectRange = true
            session.choose(visible.first { it.word != beforeRangeRejection.trim() })
            edit!!.flushChanges()
            check(edit!!.text == beforeRangeRejection && feedback.records.size == countBeforeRangeRejection)

            // A failed commit plus rejected cursor restoration must invalidate the entire ledger.
            var rejectReplacement = false
            reset(wrap = { inputConnection ->
                object : InputConnectionWrapper(inputConnection, false) {
                    override fun setSelection(start: Int, end: Int): Boolean =
                        if (rejectReplacement && start == end) false else super.setSelection(start, end)
                    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                        if (rejectReplacement) false else super.commitText(text, newCursorPosition)
                }
            })
            swipe()
            space()
            swipe()
            space()
            val beforeRestoreRejection = edit!!.text
            connection.setSelection(1, 1)
            edit!!.flushChanges()
            rejectReplacement = true
            val firstWord = beforeRestoreRejection.substringBefore(' ')
            session.choose(visible.first { it.word != firstWord })
            edit!!.flushChanges()
            rejectReplacement = false
            connection.setSelection(firstWord.length + 2, firstWord.length + 2)
            edit!!.flushChanges()
            check(edit!!.text == beforeRestoreRejection && visible.isEmpty())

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
        return benchmark
    }
}
