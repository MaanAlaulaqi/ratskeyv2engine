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
    val hasMore: Boolean = false,
    val offset: Int = entries.size,
)

internal fun searchSectionOrder(priority: SymbolSection) =
    listOf(priority) + SymbolSection.entries.filter { it != priority }

/** Main-thread lifecycle; one worker owns the offline catalog. Search cache is transient. */
internal class GroupedSymbolSearch(
    context: Context,
    private val emotes: (String, Int, Int) -> List<SymbolEntry>,
) : AutoCloseable {
    private val catalog = SymbolCatalog(context.applicationContext)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0L
    private var delayed: Runnable? = null
    private var running: Future<*>? = null
    private var closed = false
    private var cachedQuery: String? = null
    private var cached: List<SymbolResultGroup> = emptyList()
    private var loadingMore = false
    private var initialLoading = false

    private fun page(q: String, section: SymbolSection, offset: Int): SymbolResultGroup {
        val result = runCatching {
            when (section) {
                SymbolSection.EMOJI -> catalog.emojiPage(q, null, offset, PAGE)
                SymbolSection.UNICODE -> catalog.unicodePage(q, "all", offset, PAGE)
                SymbolSection.EMOTES -> emotes(q, offset, PAGE)
            }
        }
        val entries = result.getOrDefault(emptyList())
        return SymbolResultGroup(section, entries, result.isFailure,
            entries.size == PAGE, offset + entries.size)
    }

    fun request(query: String, priority: SymbolSection, publish: (List<SymbolResultGroup>, Boolean) -> Unit) {
        if (closed) return
        cancel()
        val token = generation
        val q = query.trim()
        if (q.isEmpty()) {
            publish(emptyList(), true)
            return
        }
        val order = searchSectionOrder(priority)
        if (q == cachedQuery && cached.none { it.unavailable }) {
            publish(order.mapNotNull { section -> cached.firstOrNull { it.section == section } }, true)
            return
        }
        initialLoading = true
        val task = Runnable {
            running = worker.submit {
                val groups = mutableListOf<SymbolResultGroup>()
                for ((index, section) in order.withIndex()) {
                    if (Thread.currentThread().isInterrupted) return@submit
                    groups.add(page(q, section, 0))
                    val partial = groups.toList()
                    val complete = index == order.lastIndex
                    // The opening section becomes usable immediately, without waiting for a
                    // potentially cold secondary Unicode catalog. Later groups append in order.
                    main.post {
                        if (closed || generation != token) return@post
                        if (complete) {
                            initialLoading = false
                            cachedQuery = q
                            cached = partial
                        }
                        publish(partial, complete)
                    }
                }
            }
        }
        delayed = task
        main.postDelayed(task, 30L)
    }

    fun more(query: String, group: SymbolResultGroup, publish: (SymbolResultGroup) -> Unit): Boolean {
        if (closed || initialLoading || loadingMore || !group.hasMore || cachedQuery != query.trim() ||
            cached.firstOrNull { it.section == group.section }?.offset != group.offset) return false
        val token = generation
        loadingMore = true
        running = worker.submit {
            val next = page(query.trim(), group.section, group.offset)
            main.post {
                if (closed || generation != token) return@post
                loadingMore = false
                val combined = if (next.unavailable) group.copy(unavailable = true)
                    else next.copy(entries = (group.entries + next.entries).distinctBy { it.text })
                cached = cached.map { if (it.section == group.section) combined else it }
                publish(combined)
            }
        }
        return true
    }

    fun cancel() {
        generation++
        delayed?.let(main::removeCallbacks)
        delayed = null
        running?.cancel(true)
        running = null
        loadingMore = false
        initialLoading = false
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

    companion object { private const val PAGE = 24 }
}
