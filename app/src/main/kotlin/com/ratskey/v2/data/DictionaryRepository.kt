package com.ratskey.v2.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteException
import android.provider.UserDictionary
import com.ratskey.engine.RankedLexicon
import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.layout.Language

/** Called only by the recognition worker. Assets remain offline and immutable. */
class DictionaryRepository(private val context: Context) {
    private val cache =
        object : LinkedHashMap<String, RankedLexicon>(4, .75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, RankedLexicon>?
            ): Boolean = size > 3
        }
    private val personalCache = mutableMapOf<String, RankedLexicon?>()
    private val preferences =
        context.getSharedPreferences("personal_dictionary", Context.MODE_PRIVATE)

    fun engine(language: Language): WordRecognitionEngine {
        val dictionary =
            cache.getOrPut(language.code) {
                context.assets
                    .open("dictionaries/${language.dictionary}")
                    .reader(Charsets.UTF_8)
                    .use { RankedLexicon.read(it, language.rules.mapping) }
                    .also { require(it.size > 0) { "Empty dictionary for ${language.code}" } }
            }
        val personal =
            if (personalCache.containsKey(language.code)) personalCache[language.code]
            else {
                val loaded =
                    personalWords(language)
                        .takeIf { it.isNotEmpty() }
                        ?.let { RankedLexicon(it, language.rules.mapping) }
                personalCache[language.code] = loaded
                loaded
            }
        return WordRecognitionEngine(dictionary, language.rules, personal)
    }

    fun refreshPersonal(language: Language) {
        personalCache.remove(language.code)
    }

    fun saveWord(language: Language, word: String) {
        if (word.isBlank() || '\n' in word || '\r' in word) return
        val next = preferences.getStringSet(language.code, emptySet()).orEmpty().toMutableSet()
        if (!next.add(word)) return
        preferences.edit().putStringSet(language.code, next).apply()
        personalCache.remove(language.code)
        try {
            val values =
                ContentValues().apply {
                    put(UserDictionary.Words.WORD, word)
                    put(UserDictionary.Words.FREQUENCY, 1)
                    put(UserDictionary.Words.LOCALE, language.code)
                    put(UserDictionary.Words.APP_ID, 0)
                }
            context.contentResolver.insert(UserDictionary.Words.CONTENT_URI, values)
        } catch (_: SecurityException) {} catch (_: IllegalArgumentException) {} catch (
            _: SQLiteException) {}
    }

    private fun personalWords(language: Language): List<String> {
        val words = LinkedHashSet(preferences.getStringSet(language.code, emptySet()).orEmpty())
        try {
            context.contentResolver
                .query(
                    UserDictionary.Words.CONTENT_URI,
                    arrayOf(UserDictionary.Words.WORD, UserDictionary.Words.LOCALE),
                    null,
                    null,
                    null,
                )
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val word = cursor.getString(0)
                        val locale = cursor.getString(1)
                        if (
                            !word.isNullOrEmpty() &&
                                '\n' !in word &&
                                '\r' !in word &&
                                locale != null &&
                                (locale == language.code ||
                                    locale.startsWith(language.code + "_") ||
                                    locale.startsWith(language.code + "-") ||
                                    Character.isUpperCase(word[0]))
                        )
                            words.add(word)
                    }
                }
        } catch (_: SecurityException) {} catch (_: IllegalArgumentException) {} catch (
            _: SQLiteException) {}
        return words.toList()
    }
}
