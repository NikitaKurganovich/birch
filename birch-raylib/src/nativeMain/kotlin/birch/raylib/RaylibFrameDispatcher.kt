@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package birch.raylib

import kotlin.concurrent.atomics.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * Single-threaded dispatcher whose queue is drained by the raylib frame thread.
 * Producers may dispatch concurrently, but every drained task runs on the caller;
 * callers must invoke drain and rendering on the same owner frame thread.
 */
public class RaylibFrameDispatcher : CoroutineDispatcher() {
    private val queue = AtomicReference<List<Runnable>>(emptyList())

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        while (true) {
            val current = queue.load()
            if (queue.compareAndSet(current, current + block)) return
        }
    }

    /** Runs a single wave of queued work on the calling frame thread; nested dispatches run on the next drain. */
    public fun drain() {
        val batch = queue.exchange(emptyList())
        if (batch.isEmpty()) return
        for (task in batch) task.run()
    }
}
