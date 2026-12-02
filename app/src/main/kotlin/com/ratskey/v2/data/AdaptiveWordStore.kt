package com.ratskey.v2.data

import android.content.Context
import com.ratskey.engine.AdaptiveWordModel
import com.ratskey.engine.AdaptiveWordRanker
import com.ratskey.engine.WordCandidate
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Bounded local preference store. Ranking and learning use the in-memory model; disk reads/writes
 * run on one worker. Application consumers share a single instance in the no-backup directory.
 */
class AdaptiveWordStore internal constructor(
    directory: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val worker: ExecutorService = Executors.newSingleThreadExecutor(),
) : AdaptiveWordPreferences, AutoCloseable {
    private val file = File(directory, FILE_NAME)
    private val lock = Any()
    private var model = AdaptiveWordModel()
    private var loaded = false
    private var dirty = false
    private var flushScheduled = false
    private var generation = 0L
    private val resetCallbacks = mutableListOf<(Boolean) -> Unit>()
    private var closed = false

    init { worker.execute(::load) }

    override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> =
        synchronized(lock) { AdaptiveWordRanker.rank(candidates, language, model, clock()) }

    override val resetRevision: Long
        get() = synchronized(lock) { generation }

    override fun record(language: String, word: String, explicit: Boolean) =
        synchronized(lock) { recordLocked(language, word, explicit) }

    override fun recordIfCurrent(language: String, word: String, explicit: Boolean, revision: Long) {
        synchronized(lock) {
            if (generation != revision) return
            recordLocked(language, word, explicit)
        }
    }

    private fun recordLocked(language: String, word: String, explicit: Boolean) {
        if (closed || !model.record(language, word, explicit, clock())) return
        dirty = true
        scheduleLocked()
    }

    /**
     * Clear memory immediately and invalidate pre-reset pending feedback, loads and queued writes.
     * Callbacks run on the persistence worker after the new generation is committed (or fails).
     */
    fun reset(onFinished: ((Boolean) -> Unit)? = null): Long {
        val revision = synchronized(lock) {
            if (closed) null else {
                generation++
                model = AdaptiveWordModel()
                if (onFinished != null) resetCallbacks += onFinished
                dirty = true
                scheduleLocked()
                generation
            }
        }
        if (revision != null) return revision
        onFinished?.invoke(false)
        return resetRevision
    }

    private fun scheduleLocked() {
        if (loaded && !flushScheduled) {
            flushScheduled = true
            worker.execute(::flush)
        }
    }

    private fun load() {
        val restored = readFile()
        val needsFlush = synchronized(lock) {
            if (generation == 0L) {
                val now = clock()
                model.entries().forEach { restored.merge(it, now) }
                model = restored
            }
            loaded = true
            // Use this worker directly, including if close() was called while loading.
            dirty.also { flushScheduled = it }
        }
        if (needsFlush) flush()
    }

    private fun flush() {
        while (true) {
            val (epoch, entries) = synchronized(lock) {
                if (!dirty) {
                    flushScheduled = false
                    return
                }
                dirty = false
                generation to model.entries()
            }
            val result = writeFile(epoch, entries)
            val (callbacks, failed) = synchronized(lock) {
                if (epoch != generation) {
                    // A newer reset superseded this snapshot; its pending write and callbacks
                    // stay together until the new generation is durable.
                    emptyList<(Boolean) -> Unit>() to false
                } else {
                    val failed = result == WriteResult.FAILED
                    if (failed) {
                        dirty = true
                        flushScheduled = false
                    }
                    resetCallbacks.toList().also { resetCallbacks.clear() } to failed
                }
            }
            callbacks.forEach { callback -> runCatching { callback(!failed) } }
            // Retry a failed write on the next record/reset; don't spin on a bad filesystem.
            if (failed) return
        }
    }

    private fun readFile(): AdaptiveWordModel {
        if (!file.isFile || file.length() !in 12L..MAX_FILE_BYTES) return AdaptiveWordModel()
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                require(input.readInt() == MAGIC && input.readInt() == VERSION)
                val count = input.readInt()
                require(count in 0..AdaptiveWordModel.MAX_ENTRIES)
                AdaptiveWordModel().also { result ->
                    repeat(count) {
                        require(result.restore(AdaptiveWordModel.Entry(
                            input.readUTF(),
                            input.readUTF(),
                            input.readInt(),
                            input.readLong(),
                        )))
                    }
                    require(input.read() == -1)
                }
            }
        } catch (_: IOException) {
            AdaptiveWordModel()
        } catch (_: IllegalArgumentException) {
            AdaptiveWordModel()
        }
    }

    private enum class WriteResult { COMMITTED, SUPERSEDED, FAILED }

    private fun writeFile(epoch: Long, entries: List<AdaptiveWordModel.Entry>): WriteResult {
        val staging = File(file.parentFile, file.name + ".tmp")
        return try {
            file.parentFile?.mkdirs()
            staging.outputStream().use { stream ->
                val output = DataOutputStream(stream.buffered())
                output.writeInt(MAGIC)
                output.writeInt(VERSION)
                output.writeInt(entries.size)
                entries.forEach {
                    output.writeUTF(it.language)
                    output.writeUTF(it.word)
                    output.writeInt(it.strength)
                    output.writeLong(it.updatedAt)
                }
                output.flush()
                stream.fd.sync()
            }
            // The rename and generation check are indivisible with respect to reset. Data encoding
            // and fsync are outside the lock; a superseded staging file can never be published.
            synchronized(lock) {
                when {
                    epoch != generation -> WriteResult.SUPERSEDED
                    staging.renameTo(file) -> WriteResult.COMMITTED
                    else -> WriteResult.FAILED
                }
            }
        } catch (_: IOException) {
            WriteResult.FAILED
        } finally {
            staging.delete()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            worker.shutdown()
        }
    }

    companion object {
        internal const val FILE_NAME = "adaptive_words.bin"
        private const val MAGIC = 0x524B4157 // RKAW
        private const val VERSION = 1
        private const val MAX_FILE_BYTES = 2 * 1024 * 1024L

        @Volatile private var shared: AdaptiveWordStore? = null

        /** Process-wide ownership avoids concurrent writers during IME recreation. */
        fun get(context: Context): AdaptiveWordStore =
            shared ?: synchronized(this) {
                shared ?: AdaptiveWordStore(context.noBackupFilesDir).also { shared = it }
            }
    }
}
