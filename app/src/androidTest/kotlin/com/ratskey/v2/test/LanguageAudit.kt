package com.ratskey.v2.test

import android.content.Context
import com.ratskey.engine.*
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.layout.*

/** Uses the exact installed APK's assets and real display geometry, not synthetic English rows. */
internal object LanguageAudit {
    val fixtures =
        linkedMapOf(
            "en" to "cat",
            "de" to "gut",
            "es" to "hola",
            "fr" to "merci",
            "hu" to "szia",
            "it" to "ciao",
            "ar" to "سلام",
        )
    private val accents =
        mapOf(
            "en" to "hello",
            "de" to "für",
            "es" to "más",
            "fr" to "été",
            "hu" to "köszönöm",
            "it" to "più",
            "ar" to "على",
        )

    fun run(context: Context, report: StringBuilder) {
        val repo = LayoutRepository(context)
        val dictionaries = DictionaryRepository(context)
        check(repo.languages.map { it.code }.toSet() == fixtures.keys)
        var pairs = 0
        repo.languages.forEach { lang ->
            val engine = dictionaries.engine(lang)
            val dictionary =
                context.assets.open("dictionaries/${lang.dictionary}").reader().use {
                    it.readText()
                }
            val words = dictionary.lineSequence().filter { it.isNotBlank() }.toHashSet()
            check(words.size > 40_000) { "${lang.name} lexicon unexpectedly small: ${words.size}" }
            val word = fixtures.getValue(lang.code)
            check(word in words) { "${lang.code}: fixture not in dictionary" }
            val accent = accents.getValue(lang.code)
            check(accent in words) { "${lang.code}: accent fixture not in dictionary" }
            val overrides = if (lang.latin) KeyboardSelection.choices.keys else setOf("default")
            overrides.forEach { choice ->
                val (displayName, alphaName) = repo.names(lang, choice)
                val display = repo.build(displayName, 1080, 152)
                val alpha = repo.build(alphaName, 1080, 152)
                display.keys
                    .filter { Character.isLetter(it.spec.code) }
                    .forEach { key ->
                        val token =
                            lang.rules.mapping.token(key.spec.code.toChar())
                                ?: error("${lang.code} missing mapping ${key.spec.code}")
                        val g = key.geometry
                        val hit =
                            alpha.geometry.hit(
                                alpha.geometry.corrected(g.x + g.width / 2f, g.y + g.height / 2f)
                            )
                        check(hit.token == token) {
                            "${lang.code}/$choice ${key.spec.code.toChar()} display maps to ${hit.token}, expected $token"
                        }
                    }
                pairs++
                // Check one- and two-finger ranking using the native geometry for each language.
                // Alternate layouts must align every key; default layout verifies recognition.
                if (choice == "default") {
                    if (lang.code == "fr") {
                        val typed =
                            "cœur"
                                .mapIndexed { i, c ->
                                    WordRecognitionEngine.typedTrace(
                                        2000L + i * 30,
                                        alpha.geometry,
                                        c,
                                        lang.rules.mapping,
                                    ) ?: error("French ligature $c unmapped")
                                }
                        check(
                            engine.correct(typed, alpha.geometry, "cœur").candidates.any {
                                it.word == "cœur"
                            }
                        )
                        report.appendLine(
                            "PASS French ligatures map to base keys and preserve typed cœur"
                        )
                    }
                    val tokens = lang.rules.mapping.encode(word).map { it.toInt().toChar() }
                    val single = traces(alpha.geometry, listOf(tokens))
                    val two =
                        traces(
                            alpha.geometry,
                            listOf(
                                tokens.filterIndexed { i, _ -> i % 2 == 0 },
                                tokens.filterIndexed { i, _ -> i % 2 == 1 },
                            ),
                        )
                    val oneNames = engine.analyze(single).candidates.map { it.word }
                    val twoNames = engine.analyze(two).candidates.map { it.word }
                    check(word in oneNames) { "${lang.code} one-finger '$word' absent: $oneNames" }
                    check(word in twoNames) { "${lang.code} two-finger '$word' absent: $twoNames" }
                    val typed =
                        accent.mapIndexed { i, c ->
                            WordRecognitionEngine.typedTrace(
                                1000L + i * 30,
                                alpha.geometry,
                                c,
                                lang.rules.mapping,
                            ) ?: error("${lang.code} unmapped typed character $c")
                        }
                    val corrected = engine.correct(typed, alpha.geometry, accent)
                    check(
                        corrected.candidates.any { it.word == accent } ||
                            corrected.wordFound == accent
                    ) {
                        "${lang.code} exact typed '$accent' absent: ${corrected.candidates}"
                    }
                    report.appendLine(
                        "PASS language ${lang.code}: ${words.size} unique entries; native one/two-finger '$word', typed '$accent' (top: ${twoNames.first()})"
                    )
                }
            }
        }
        report.appendLine(
            "PASS all $pairs language/layout pairs have aligned display and recognition geometry"
        )
    }

    private fun traces(geometry: KeyboardGeometry, groups: List<List<Char>>): List<GestureTrace> =
        groups.mapIndexedNotNull { tag, letters ->
            if (letters.isEmpty()) return@mapIndexedNotNull null
            val start = 100L + tag * 20
            val end = 400L + tag * 10
            TraceBuilder(tag, start, geometry)
                .apply {
                    letters.forEachIndexed { i, token ->
                        val key = geometry.key(token) ?: error("Missing target $token")
                        acquire(
                            key.x + key.width / 2f,
                            key.y + key.height / 2f,
                            start + (end - start) * i / maxOf(1, letters.lastIndex),
                            false,
                        )
                    }
                }
                .finish(end)
        }
}
