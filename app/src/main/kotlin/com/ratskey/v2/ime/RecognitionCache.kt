package com.ratskey.v2.ime

import android.util.Log
import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.layout.Language
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Loads immutable recognition snapshots off-thread; interactive matching stays synchronous. */
class RecognitionCache(
    private val dictionaries: DictionaryRepository,
    private val onStateChanged: (String) -> Unit = {},
) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor()
    private val queued = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val failed = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    @Volatile private var snapshots: Map<String, WordRecognitionEngine> = emptyMap()

    fun ready(language: Language): WordRecognitionEngine? = snapshots[language.code]

    fun unavailable(language: Language): Boolean =
        language.code in failed && language.code !in queued

    private fun publish(language: Language) {
        try {
            val engine = dictionaries.engine(language)
            snapshots =
                (snapshots - language.code + (language.code to engine))
                    .entries
                    .toList()
                    .takeLast(3)
                    .associate { it.key to it.value }
            failed.remove(language.code)
        } catch (error: Exception) {
            failed.add(language.code)
            Log.e("RatsKeyDictionary", "Cannot load dictionary for ${language.code}", error)
        }
    }

    fun refreshPersonal(language: Language) {
        executor.execute {
            dictionaries.refreshPersonal(language)
            publish(language)
            onStateChanged(language.code)
        }
    }

    fun warm(language: Language) {
        if (ready(language) != null || !queued.add(language.code)) return
        failed.remove(language.code)
        executor.execute {
            try {
                if (ready(language) == null) publish(language)
            } finally {
                queued.remove(language.code)
                onStateChanged(language.code)
            }
        }
    }

    fun save(language: Language, word: String) {
        executor.execute {
            dictionaries.saveWord(language, word)
            publish(language)
            onStateChanged(language.code)
        }
    }

    override fun close() {
        executor.shutdownNow()
    }
}
