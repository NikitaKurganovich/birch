@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.coroutines.InternalCoroutinesApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

package dev.babananick.birch.gtk

import dev.babananick.birch.gtk.cinterop.birch_gtk_idle_add
import dev.babananick.birch.gtk.cinterop.birch_gtk_source_remove
import dev.babananick.birch.gtk.cinterop.birch_gtk_timeout_add
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

private const val G_SOURCE_REMOVE = 0

private val disposeStableRefCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val runRunnableIdleCallback = staticCFunction { ptr: COpaquePointer? ->
    val runnable = ptr?.asStableRef<Runnable>()?.get()
    runnable?.run()
    G_SOURCE_REMOVE
}

private class ResumeDelayState(val continuation: CancellableContinuation<Unit>) {
    val sourceId = AtomicInt(0)
    val completed = AtomicBoolean(false)
}

private val runResumeDelayCallback = staticCFunction { ptr: COpaquePointer? ->
    val state = ptr?.asStableRef<ResumeDelayState>()?.get()
    if (state != null && state.completed.compareAndSet(expectedValue = false, newValue = true)) {
        if (state.continuation.isActive) {
            state.continuation.resume(Unit)
        }
    }
    G_SOURCE_REMOVE
}

private class TimeoutRunnableState(val block: Runnable) {
    val sourceId = AtomicInt(0)
    val completed = AtomicBoolean(false)
}

private val runTimeoutRunnableCallback = staticCFunction { ptr: COpaquePointer? ->
    val state = ptr?.asStableRef<TimeoutRunnableState>()?.get()
    if (state != null && state.completed.compareAndSet(expectedValue = false, newValue = true)) {
        state.block.run()
    }
    G_SOURCE_REMOVE
}

/**
 * Coroutine dispatcher and [Delay] implementation backed by GLib's default
 * `GMainContext`. All dispatches and timers execute on the GTK main thread.
 */
internal class GlibMainDispatcher : CoroutineDispatcher(), Delay {

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        val ref = StableRef.create(block)
        birch_gtk_idle_add(runRunnableIdleCallback, ref.asCPointer(), disposeStableRefCallback)
    }

    override fun scheduleResumeAfterDelay(
        timeMillis: Long,
        continuation: CancellableContinuation<Unit>,
    ) {
        if (!continuation.isActive) return
        val state = ResumeDelayState(continuation)
        val ref = StableRef.create(state)
        val sourceId = if (timeMillis <= 0L) {
            birch_gtk_idle_add(runResumeDelayCallback, ref.asCPointer(), disposeStableRefCallback)
        } else {
            val clamped = timeMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toUInt()
            birch_gtk_timeout_add(clamped, runResumeDelayCallback, ref.asCPointer(), disposeStableRefCallback)
        }
        state.sourceId.store(sourceId.toInt())
        continuation.invokeOnCancellation {
            if (state.completed.compareAndSet(expectedValue = false, newValue = true)) {
                val id = state.sourceId.load().toUInt()
                if (id != 0u) {
                    birch_gtk_source_remove(id)
                }
            }
        }
    }

    override fun invokeOnTimeout(
        timeMillis: Long,
        block: Runnable,
        context: CoroutineContext,
    ): DisposableHandle {
        val state = TimeoutRunnableState(block)
        val ref = StableRef.create(state)
        val sourceId = if (timeMillis <= 0L) {
            birch_gtk_idle_add(runTimeoutRunnableCallback, ref.asCPointer(), disposeStableRefCallback)
        } else {
            val clamped = timeMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toUInt()
            birch_gtk_timeout_add(clamped, runTimeoutRunnableCallback, ref.asCPointer(), disposeStableRefCallback)
        }
        state.sourceId.store(sourceId.toInt())
        return DisposableHandle {
            if (state.completed.compareAndSet(expectedValue = false, newValue = true)) {
                val id = state.sourceId.load().toUInt()
                if (id != 0u) {
                    birch_gtk_source_remove(id)
                }
            }
        }
    }
}
