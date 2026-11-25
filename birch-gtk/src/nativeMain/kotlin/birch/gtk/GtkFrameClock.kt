@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package birch.gtk

import birch.core.FramePulseClock
import birch.core.devtools.FrameMonitor
import birch.gtk.cinterop.GdkFrameClock
import birch.gtk.cinterop.GtkWidget
import birch.gtk.cinterop.birch_gtk_frame_clock_get_frame_time_nanos
import birch.gtk.cinterop.birch_gtk_idle_add
import birch.gtk.cinterop.birch_gtk_monotonic_time_nanos
import birch.gtk.cinterop.birch_gtk_widget_add_tick_callback
import birch.gtk.cinterop.birch_gtk_widget_remove_tick_callback
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val G_SOURCE_REMOVE = 0
private const val G_SOURCE_CONTINUE = 1

private val tickDisposeCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val frameTickCallback = staticCFunction {
    _: CPointer<GtkWidget>?,
    frameClock: CPointer<GdkFrameClock>?,
    userData: COpaquePointer?,
    ->
    val clock = userData?.asStableRef<GtkFrameClock>()?.get() ?: return@staticCFunction G_SOURCE_REMOVE
    if (clock.onTick(frameClock)) G_SOURCE_CONTINUE else G_SOURCE_REMOVE
}

private val ensureTickIdleCallback = staticCFunction { ptr: COpaquePointer? ->
    val clock = ptr?.asStableRef<GtkFrameClock>()?.get()
    clock?.ensureTickScheduledOnMain()
    G_SOURCE_REMOVE
}

/**
 * On-demand GTK4 [FramePulseClock] driven by `gtk_widget_add_tick_callback`.
 *
 * When no animation frame waiters or pending UI flushes exist, the tick callback
 * removes itself (`G_SOURCE_REMOVE`) so idle windows consume zero CPU.
 */
internal class GtkFrameClock(
    private val widget: CPointer<GtkWidget>,
    private val onAfterPulse: () -> Unit,
) : FramePulseClock() {

    private var tickId: UInt = 0u
    private var lastFrameNanos: Long = -1L
    private val stopped = AtomicBoolean(false)
    private val tickActive = AtomicBoolean(false)
    private val dirtyRequested = AtomicBoolean(false)
    private val idleScheduled = AtomicBoolean(false)

    /** Requests a frame update (used when CSS/layout changes outside a waiter). */
    fun requestUpdate() {
        if (stopped.load()) return
        dirtyRequested.store(true)
        scheduleEnsureOnMain()
    }

    override fun onWaiterRegistered() {
        if (stopped.load()) return
        scheduleEnsureOnMain()
    }

    private fun scheduleEnsureOnMain() {
        if (stopped.load() || tickActive.load()) return
        if (!idleScheduled.compareAndSet(expectedValue = false, newValue = true)) return
        val ref = StableRef.create(this)
        birch_gtk_idle_add(ensureTickIdleCallback, ref.asCPointer(), tickDisposeCallback)
    }

    internal fun ensureTickScheduledOnMain() {
        idleScheduled.store(false)
        if (stopped.load() || tickId != 0u) return
        if (!hasWaiters && !dirtyRequested.load()) return
        tickActive.store(true)
        val ref = StableRef.create(this)
        val id = birch_gtk_widget_add_tick_callback(
            widget,
            frameTickCallback,
            ref.asCPointer(),
            tickDisposeCallback,
        )
        tickId = id
        if (id == 0u) {
            tickActive.store(false)
        }
    }

    internal fun onTick(frameClock: CPointer<GdkFrameClock>?): Boolean {
        if (stopped.load()) {
            tickId = 0u
            tickActive.store(false)
            return false
        }
        val nowNanos = if (frameClock != null) {
            birch_gtk_frame_clock_get_frame_time_nanos(frameClock)
        } else {
            birch_gtk_monotonic_time_nanos()
        }
        if (lastFrameNanos >= 0L) {
            FrameMonitor.recordFrame(nowNanos - lastFrameNanos)
        }
        lastFrameNanos = nowNanos

        dirtyRequested.store(false)
        pulse(nowNanos)
        onAfterPulse()

        val keepGoing = !stopped.load() && (hasWaiters || dirtyRequested.load())
        if (!keepGoing) {
            tickId = 0u
            lastFrameNanos = -1L
            tickActive.store(false)
            if (!stopped.load() && (hasWaiters || dirtyRequested.load())) {
                scheduleEnsureOnMain()
            }
        }
        return keepGoing
    }

    fun stop() {
        stopped.store(true)
        dirtyRequested.store(false)
        tickActive.store(false)
        if (tickId != 0u) {
            val id = tickId
            tickId = 0u
            birch_gtk_widget_remove_tick_callback(widget, id)
        }
    }
}
