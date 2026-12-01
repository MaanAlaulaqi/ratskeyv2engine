package com.ratskey.v2.ui

/** Main-thread state for a continuous grid backed by bounded catalog fetches. */
internal class IncrementalResults<T>(private val batchSize: Int) {
    data class Request(val generation: Long, val offset: Int, val count: Int)

    private val loaded = mutableListOf<T>()
    val items: List<T>
        get() = loaded
    private var generation = 0L
    private var pending: Request? = null
    private var exhausted = false

    init {
        require(batchSize > 0)
    }

    fun reset() {
        generation++
        pending = null
        exhausted = false
        loaded.clear()
    }

    fun next(): Request? {
        if (exhausted || pending != null) return null
        return Request(generation, loaded.size, batchSize).also { pending = it }
    }

    fun accept(request: Request, batch: List<T>): Boolean {
        if (pending != request) return false
        loaded.addAll(batch)
        exhausted = batch.size < batchSize
        pending = null
        return true
    }
}
