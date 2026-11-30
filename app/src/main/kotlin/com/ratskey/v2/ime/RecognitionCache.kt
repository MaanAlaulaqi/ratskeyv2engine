package com.ratskey.v2.ime

import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.layout.Language
import java.util.concurrent.Executors

/** Loads immutable recognition snapshots off-thread; never schedules interactive recognition. */
class RecognitionCache(private val dictionaries: DictionaryRepository) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var snapshots: Map<String, WordRecognitionEngine> = emptyMap()

    fun ready(language: Language): WordRecognitionEngine? = snapshots[language.code]

    private fun publish(language: Language) {
        val engine = runCatching { dictionaries.engine(language) }.getOrNull() ?: return
        // Keep the most recently loaded three languages; readers never block a loader.
        snapshots =
            (snapshots - language.code + (language.code to engine))
                .entries
                .toList()
                .takeLast(3)
                .associate { it.key to it.value }
    }

    fun refreshPersonal(language: Language) {
        executor.execute {
            dictionaries.refreshPersonal(language)
            publish(language)
        }
    }

    fun warm(language: Language) {
        if (ready(language) == null) executor.execute { publish(language) }
    }

    fun save(language: Language, word: String) {
        executor.execute {
            dictionaries.saveWord(language, word)
            publish(language)
        }
    }

    override fun close() {
        executor.shutdownNow()
    }
}
