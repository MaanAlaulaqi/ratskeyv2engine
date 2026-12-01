package com.ratskey.v2.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.ratskey.v2.data.SymbolCatalog
import com.ratskey.v2.data.SymbolEntry
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal data class SymbolResultGroup(
    val section: SymbolSection,
    val entries: List<SymbolEntry>,
    val unavailable: Boolean = false,
)

internal fun searchSectionOrder(priority: SymbolSection) =
    listOf(priority) + SymbolSection.entries.filter { it != priority }

/** Main-thread request lifecycle; one worker owns the offline catalog. */
internal class GroupedSymbolSearch(context: Context, private val emotes: (String) -> List<SymbolEntry>) : AutoCloseable {
    private val catalog = SymbolCatalog(context.applicationContext)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0L
    private var delayed: Runnable? = null
    private var running: Future<*>? = null
    private var closed = false
    private var cachedQuery: String? = null
    private var cached: List<SymbolResultGroup> = emptyList()

    fun request(query: String, priority: SymbolSection, publish: (List<SymbolResultGroup>) -> Unit) {
        if (closed) return
        cancel()
        val token = generation
        val q = query.trim()
        if (q.isEmpty()) {
            publish(emptyList())
            return
        }
        val order = searchSectionOrder(priority)
        if (q == cachedQuery) {
            publish(order.mapNotNull { section -> cached.firstOrNull { it.section == section } })
            return
        }
        val task = Runnable {
            running = worker.submit {
                val groups = order.map { section ->
                    if (Thread.currentThread().isInterrupted) return@submit
                    val result = runCatching {
                        when (section) {
                            SymbolSection.EMOJI -> catalog.emojiPage(q, null, 0, 48)
                            SymbolSection.UNICODE -> catalog.unicodePage(q, "all", 0, 48)
                            SymbolSection.EMOTES -> emotes(q).take(48)
                        }
                    }
                    SymbolResultGroup(section, result.getOrDefault(emptyList()), result.isFailure)
                }
                main.post {
                    if (closed || generation != token) return@post
                    cachedQuery = q
                    cached = groups
                    publish(groups)
                }
            }
        }
        delayed = task
        main.postDelayed(task, 30L)
    }

    fun cancel() {
        generation++
        delayed?.let(main::removeCallbacks)
        delayed = null
        running?.cancel(true)
        running = null
    }

    fun clear() {
        cancel()
        cachedQuery = null
        cached = emptyList()
    }

    override fun close() {
        if (closed) return
        closed = true
        clear()
        worker.execute { catalog.close() }
        worker.shutdown()
    }
}
