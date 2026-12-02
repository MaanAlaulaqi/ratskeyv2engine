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
    private var closed = false

    init { worker.execute(::load) }

    override fun rank(language: String, candidates: List<WordCandidate>): List<WordCandidate> =
        synchronized(lock) { AdaptiveWordRanker.rank(candidates, language, model, clock()) }

    override fun record(language: String, word: String, explicit: Boolean) {
        synchronized(lock) {
            if (closed || !model.record(language, word, explicit, clock())) return
            dirty = true
            scheduleLocked()
        }
    }

    /** Invalidate pre-reset loading and queued writes as well as the current memory model. */
    fun reset() {
        synchronized(lock) {
            if (closed) return
            generation++
            model = AdaptiveWordModel()
            dirty = true
            scheduleLocked()
        }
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
            if (!writeFile(epoch, entries)) {
                val superseded = synchronized(lock) {
                    dirty = true
                    (epoch != generation).also { if (!it) flushScheduled = false }
                }
                // Honor a superseding reset even if the obsolete write failed. Otherwise retry
                // on the next record/reset; never spin on an unavailable filesystem.
                if (!superseded) return
            }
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

    private fun writeFile(epoch: Long, entries: List<AdaptiveWordModel.Entry>): Boolean {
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
            synchronized(lock) { epoch != generation || staging.renameTo(file) }
        } catch (_: IOException) {
            false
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
