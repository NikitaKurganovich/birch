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

internal val gtkDisposeStableRefCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val runRunnableIdleCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Runnable>()?.get()?.run()
    G_SOURCE_REMOVE
}

private class DelayedSourceState(private val action: () -> Unit) {
    val sourceId = AtomicInt(0)
    val completed = AtomicBoolean(false)

    fun fire() {
        if (completed.compareAndSet(expectedValue = false, newValue = true)) {
            action()
        }
    }

    fun cancel() {
        if (completed.compareAndSet(expectedValue = false, newValue = true)) {
            val id = sourceId.load().toUInt()
            if (id != 0u) birch_gtk_source_remove(id)
        }
    }
}

private val runDelayedSourceCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<DelayedSourceState>()?.get()?.fire()
    G_SOURCE_REMOVE
}

/**
 * Coroutine dispatcher and [Delay] implementation backed by GLib's default
 * `GMainContext`. All dispatches and timers execute on the GTK main thread.
 */
internal class GlibMainDispatcher : CoroutineDispatcher(), Delay {

    private fun scheduleDelayedSource(timeMillis: Long, action: () -> Unit): DelayedSourceState {
        val state = DelayedSourceState(action)
        val ref = StableRef.create(state)
        val sourceId = if (timeMillis <= 0L) {
            birch_gtk_idle_add(runDelayedSourceCallback, ref.asCPointer(), gtkDisposeStableRefCallback)
        } else {
            val clamped = timeMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toUInt()
            birch_gtk_timeout_add(clamped, runDelayedSourceCallback, ref.asCPointer(), gtkDisposeStableRefCallback)
        }
        state.sourceId.store(sourceId.toInt())
        return state
    }

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        val ref = StableRef.create(block)
        birch_gtk_idle_add(runRunnableIdleCallback, ref.asCPointer(), gtkDisposeStableRefCallback)
    }

    override fun scheduleResumeAfterDelay(
        timeMillis: Long,
        continuation: CancellableContinuation<Unit>,
    ) {
        if (!continuation.isActive) return
        val state = scheduleDelayedSource(timeMillis) {
            if (continuation.isActive) continuation.resume(Unit)
        }
        continuation.invokeOnCancellation { state.cancel() }
    }

    override fun invokeOnTimeout(
        timeMillis: Long,
        block: Runnable,
        context: CoroutineContext,
    ): DisposableHandle {
        val state = scheduleDelayedSource(timeMillis) { block.run() }
        return DisposableHandle { state.cancel() }
    }
}

internal val SharedGlibMainDispatcher: GlibMainDispatcher = GlibMainDispatcher()
