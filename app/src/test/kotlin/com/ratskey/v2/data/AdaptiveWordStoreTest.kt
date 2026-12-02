package com.ratskey.v2.data

import com.ratskey.engine.WordCandidate
import java.io.File
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdaptiveWordStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = 1_800_000_000_000L

    private val candidates = listOf(
        WordCandidate("car", 1000, 0),
        WordCandidate("cat", 850, 1),
    )

    private fun open(file: File, queue: ManualExecutor) = AdaptiveWordStore(file, { now }, queue)

    @Test
    fun recordsAreImmediatelyRankableAndPersistAcrossRestart() {
        val file = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(file, queue)
        repeat(3) { store.record("en", "cat", true) }
        assertEquals("cat", store.rank("en", candidates).first().word)
        assertTrue(file.listFiles().orEmpty().isEmpty())
        queue.drain()
        store.close()
        val restartedQueue = ManualExecutor()
        val restarted = open(file, restartedQueue)
        assertSame(candidates, restarted.rank("en", candidates))
        restartedQueue.drain()
        assertEquals("cat", restarted.rank("en", candidates).first().word)
        assertSame(candidates, restarted.rank("fr", candidates))
        restarted.close()
    }

    @Test
    fun resetBeforeLoadPreventsOldPreferencesReturning() {
        val folder = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(folder, queue)
        repeat(4) { store.record("en", "cat", true) }
        queue.drain()
        store.close()
        val restartedQueue = ManualExecutor()
        val restarted = open(folder, restartedQueue)
        restarted.reset()
        assertSame(candidates, restarted.rank("en", candidates))
        restartedQueue.drain()
        assertSame(candidates, restarted.rank("en", candidates))
        restarted.close()
        val finalQueue = ManualExecutor()
        val finalStore = open(folder, finalQueue)
        finalQueue.drain()
        assertSame(candidates, finalStore.rank("en", candidates))
        finalStore.close()
    }

    @Test
    fun queuedWritesCannotRestorePreResetModel() {
        val path = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(path, queue)
        queue.drain()
        repeat(4) { store.record("en", "cat", true) }
        assertEquals(1, queue.size)
        store.reset()
        store.record("en", "car", true)
        assertSame(candidates, store.rank("en", candidates))
        queue.drain()
        store.close()
        val newQueue = ManualExecutor()
        val restarted = open(path, newQueue)
        newQueue.drain()
        assertSame(candidates, restarted.rank("en", candidates))
        val reversed = listOf(candidates[1].copy(score = 1000), candidates[0].copy(score = 950))
        assertEquals("car", restarted.rank("en", reversed).first().word)
        restarted.close()
    }

    @Test
    fun corruptedDataRecoversToEmptyAndCanBeSavedAgain() {
        val path = folder.newFolder()
        File(path, AdaptiveWordStore.FILE_NAME).writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val queue = ManualExecutor()
        val store = open(path, queue)
        queue.drain()
        assertSame(candidates, store.rank("en", candidates))
        repeat(3) { store.record("en", "cat", true) }
        queue.drain()
        store.close()
        val restartedQueue = ManualExecutor()
        val restarted = open(path, restartedQueue)
        restartedQueue.drain()
        assertEquals("cat", restarted.rank("en", candidates).first().word)
        restarted.close()
    }

    @Test
    fun pendingAcceptanceMergesWithPersistedPreferencesDuringLoad() {
        val path = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(path, queue)
        store.record("en", "cat", true)
        queue.drain()
        store.close()
        val pendingQueue = ManualExecutor()
        val pending = open(path, pendingQueue)
        pending.record("en", "cat", true)
        assertSame(candidates, pending.rank("en", candidates))
        pendingQueue.drain()
        assertEquals("cat", pending.rank("en", candidates).first().word)
        pending.close()
    }

    @Test
    fun resetStatusWaitsForDurableWriteAndFailureCanBeRetried() {
        val path = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(path, queue)
        repeat(4) {
            store.record("en", "cat", true)
            store.record("fr", "cat", true)
        }
        queue.drain()
        val staging = File(path, AdaptiveWordStore.FILE_NAME + ".tmp")
        assertTrue(staging.mkdir())
        val outcomes = mutableListOf<Boolean>()
        val before = store.resetRevision
        store.reset { outcomes += it }
        assertTrue(store.resetRevision > before)
        assertSame(candidates, store.rank("en", candidates))
        assertSame(candidates, store.rank("fr", candidates))
        assertTrue(outcomes.isEmpty())
        queue.drain()
        assertEquals(listOf(false), outcomes)
        store.close()

        val reopenedQueue = ManualExecutor()
        val reopened = open(path, reopenedQueue)
        reopenedQueue.drain()
        assertEquals("cat", reopened.rank("en", candidates).first().word)
        assertEquals("cat", reopened.rank("fr", candidates).first().word)
        reopened.reset { outcomes += it }
        assertEquals(listOf(false), outcomes)
        reopenedQueue.drain()
        assertEquals(listOf(false, true), outcomes)
        reopened.close()

        val finalQueue = ManualExecutor()
        val finalStore = open(path, finalQueue)
        finalQueue.drain()
        assertSame(candidates, finalStore.rank("en", candidates))
        assertSame(candidates, finalStore.rank("fr", candidates))
        finalStore.close()
    }

    @Test
    fun resetRejectsStaleAcceptanceTokenAndCompletesSupersedingRequests() {
        val path = folder.newFolder()
        val queue = ManualExecutor()
        val store = open(path, queue)
        queue.drain()
        val oldRevision = store.resetRevision
        repeat(4) { store.record("en", "cat", true) }
        val outcomes = mutableListOf<Boolean>()
        store.reset { outcomes += it }
        store.reset { outcomes += it }
        repeat(4) { store.recordIfCurrent("en", "cat", true, oldRevision) }
        assertSame(candidates, store.rank("en", candidates))
        assertTrue(outcomes.isEmpty())
        queue.drain()
        assertEquals(listOf(true, true), outcomes)
        store.close()
    }

    private class ManualExecutor : AbstractExecutorService() {
        private var stopped = false
        private val tasks = ArrayDeque<Runnable>()
        val size get() = tasks.size
        override fun execute(command: Runnable) { check(!stopped); tasks.addLast(command) }
        fun drain() { while (tasks.isNotEmpty()) tasks.removeFirst().run() }
        override fun shutdown() { stopped = true }
        override fun shutdownNow() = tasks.toMutableList().also { tasks.clear(); shutdown() }
        override fun isShutdown() = stopped
        override fun isTerminated() = stopped && tasks.isEmpty()
        override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = isTerminated
    }
}
