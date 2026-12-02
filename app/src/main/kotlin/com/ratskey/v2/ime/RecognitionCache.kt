package com.ratskey.v2.ime

import android.util.Log
import android.os.Handler
import android.os.Looper
import com.ratskey.engine.WordRecognitionEngine
import com.ratskey.v2.data.DictionaryRepository
import com.ratskey.v2.layout.Language
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

enum class DictionarySaveResult { SAVED, SAVED_REFRESH_PENDING, FAILED }

/** Loads immutable recognition snapshots off-thread; interactive matching stays synchronous. */
class RecognitionCache(
    private val dictionaries: DictionaryRepository,
    private val onStateChanged: (String) -> Unit = {},
) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor()
    private val queued = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val failed = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    @Volatile private var snapshots: Map<String, WordRecognitionEngine> = emptyMap()
    @Volatile private var closed = false

    private fun stateChanged(code: String) {
        if (!closed) onStateChanged(code)
    }

    fun ready(language: Language): WordRecognitionEngine? = snapshots[language.code]

    fun unavailable(language: Language): Boolean =
        language.code in failed && language.code !in queued

    private fun publish(language: Language): Boolean {
        return try {
            val engine = dictionaries.engine(language)
            snapshots =
                (snapshots - language.code + (language.code to engine))
                    .entries
                    .toList()
                    .takeLast(3)
                    .associate { it.key to it.value }
            failed.remove(language.code)
            true
        } catch (error: Exception) {
            failed.add(language.code)
            Log.e("RatsKeyDictionary", "Cannot load dictionary for ${language.code}", error)
            false
        }
    }

    fun refreshPersonal(language: Language) {
        if (closed) return
        executor.execute {
            dictionaries.refreshPersonal(language)
            publish(language)
            stateChanged(language.code)
        }
    }

    fun warm(language: Language) {
        if (closed || ready(language) != null || !queued.add(language.code)) return
        failed.remove(language.code)
        executor.execute {
            try {
                if (ready(language) == null) publish(language)
            } finally {
                queued.remove(language.code)
                stateChanged(language.code)
            }
        }
    }

    fun save(language: Language, word: String, onComplete: (DictionarySaveResult) -> Unit) {
        if (closed) {
            onComplete(DictionarySaveResult.FAILED)
            return
        }
        executor.execute {
            val saved = runCatching { dictionaries.saveWord(language, word) }.getOrDefault(false)
            val result = when {
                !saved -> DictionarySaveResult.FAILED
                publish(language) -> DictionarySaveResult.SAVED
                else -> {
                    // Don't leave the stale pre-save snapshot active after a failed refresh.
                    snapshots = snapshots - language.code
                    DictionarySaveResult.SAVED_REFRESH_PENDING
                }
            }
            stateChanged(language.code)
            if (!closed) Handler(Looper.getMainLooper()).post {
                if (!closed) onComplete(result)
            }
        }
    }

    override fun close() {
        closed = true
        // Finish already accepted explicit saves even if the IME is recreated.
        executor.shutdown()
    }
}
