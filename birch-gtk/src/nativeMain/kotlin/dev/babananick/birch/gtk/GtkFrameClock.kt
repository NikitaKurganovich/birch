@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.devtools.FrameMonitor
import dev.babananick.birch.gtk.cinterop.GdkFrameClock
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_frame_clock_get_frame_time_nanos
import dev.babananick.birch.gtk.cinterop.birch_gtk_idle_add
import dev.babananick.birch.gtk.cinterop.birch_gtk_monotonic_time_nanos
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_disconnect
import dev.babananick.birch.gtk.cinterop.birch_gtk_source_remove
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_tick_callback
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_mapped
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_on_map
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_on_unmap
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_tick_callback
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

private val sharedTickCallback = staticCFunction {
    _: CPointer<GtkWidget>?,
    frameClock: CPointer<GdkFrameClock>?,
    userData: COpaquePointer?,
    ->
    val clock = userData?.asStableRef<SharedGtkFrameClock>()?.get() ?: return@staticCFunction G_SOURCE_REMOVE
    if (clock.onTick(frameClock)) G_SOURCE_CONTINUE else G_SOURCE_REMOVE
}

private val sharedEnsureIdleCallback = staticCFunction { ptr: COpaquePointer? ->
    val clock = ptr?.asStableRef<SharedGtkFrameClock>()?.get()
    clock?.ensureScheduledOnMain()
    G_SOURCE_REMOVE
}

private val sharedWidgetMapCallback = staticCFunction { ptr: COpaquePointer? ->
    val entry = ptr?.asStableRef<SharedGtkFrameClock.WidgetEntry>()?.get()
    entry?.onMapChanged(mapped = true)
    Unit
}

private val sharedWidgetUnmapCallback = staticCFunction { ptr: COpaquePointer? ->
    val entry = ptr?.asStableRef<SharedGtkFrameClock.WidgetEntry>()?.get()
    entry?.onMapChanged(mapped = false)
    Unit
}

/**
 * On-demand GTK4 [FramePulseClock] driven by `gtk_widget_add_tick_callback`.
 */
internal class GtkFrameClock(
    private val widget: CPointer<GtkWidget>,
    private val onAfterPulse: () -> Unit,
) : FramePulseClock() {

    private var tickId: UInt = 0u
    private var idleSourceId: UInt = 0u
    private var lastFrameNanos: Long = -1L
    private val stopped = AtomicBoolean(false)
    private val tickActive = AtomicBoolean(false)
    private val dirtyRequested = AtomicBoolean(false)
    private val idleScheduled = AtomicBoolean(false)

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
        idleSourceId = birch_gtk_idle_add(ensureTickIdleCallback, ref.asCPointer(), tickDisposeCallback)
    }

    internal fun ensureTickScheduledOnMain() {
        idleSourceId = 0u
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
        idleScheduled.store(false)
        val pendingIdle = idleSourceId
        idleSourceId = 0u
        if (pendingIdle != 0u) {
            birch_gtk_source_remove(pendingIdle)
        }
        if (tickId != 0u) {
            val id = tickId
            tickId = 0u
            birch_gtk_widget_remove_tick_callback(widget, id)
        }
    }
}

/**
 * Shared map-aware [FramePulseClock] across all embedded `BirchGtk.mountWidget`
 * instances. Ticks via `gtk_widget_add_tick_callback` on an active mapped widget
 * and automatically pauses when all Birch widgets are unmapped (e.g. hidden tabs).
 */
internal class SharedGtkFrameClock : FramePulseClock() {

    internal class WidgetEntry(
        val owner: SharedGtkFrameClock,
        val widget: CPointer<GtkWidget>,
        val onAfterPulse: () -> Unit,
    ) {
        var mapped: Boolean = birch_gtk_widget_get_mapped(widget) != 0
        var mapHandlerId: ULong = 0uL
        var unmapHandlerId: ULong = 0uL
        var dirty: Boolean = false
        var unregistered: Boolean = false

        fun onMapChanged(mapped: Boolean) {
            if (unregistered) return
            this.mapped = mapped
            owner.onWidgetMapChanged(this, mapped)
        }
    }

    private val widgets = mutableListOf<WidgetEntry>()
    private var tickEntry: WidgetEntry? = null
    private var tickId: UInt = 0u
    private var idleSourceId: UInt = 0u
    private var lastFrameNanos: Long = -1L
    private val stopped = AtomicBoolean(false)
    private val tickActive = AtomicBoolean(false)
    private val idleScheduled = AtomicBoolean(false)
    private var isPulsing = false
    private var unmappedPulseBudget = 0

    fun start() {
        stopped.store(false)
    }

    fun registerWidget(
        widget: CPointer<GtkWidget>,
        onAfterPulse: () -> Unit,
    ): WidgetEntry {
        stopped.store(false)
        val entry = WidgetEntry(this, widget, onAfterPulse)
        val mapRef = StableRef.create(entry)
        entry.mapHandlerId = birch_gtk_widget_on_map(
            widget,
            sharedWidgetMapCallback,
            mapRef.asCPointer(),
            tickDisposeCallback,
        )
        val unmapRef = StableRef.create(entry)
        entry.unmapHandlerId = birch_gtk_widget_on_unmap(
            widget,
            sharedWidgetUnmapCallback,
            unmapRef.asCPointer(),
            tickDisposeCallback,
        )
        widgets.add(entry)
        return entry
    }

    fun requestUpdate(entry: WidgetEntry) {
        if (stopped.load() || entry.unregistered) return
        entry.dirty = true
        scheduleEnsureOnMain()
    }

    fun unregisterWidget(entry: WidgetEntry) {
        if (entry.unregistered) return
        entry.unregistered = true
        entry.dirty = false
        if (entry.mapHandlerId != 0uL) {
            birch_gtk_signal_disconnect(entry.widget, entry.mapHandlerId)
            entry.mapHandlerId = 0uL
        }
        if (entry.unmapHandlerId != 0uL) {
            birch_gtk_signal_disconnect(entry.widget, entry.unmapHandlerId)
            entry.unmapHandlerId = 0uL
        }
        widgets.remove(entry)
        if (tickEntry === entry) {
            detachTick()
            if (hasWorkPending()) {
                scheduleEnsureOnMain()
            }
        }
    }

    override fun onWaiterRegistered() {
        if (stopped.load()) return
        if (!isPulsing) {
            // One-shot budget for recomposition waiters scheduled outside a frame pulse
            // (e.g. prop updates while unmapped or in headless tests) without spinning
            // animations when all widgets are unmapped.
            unmappedPulseBudget = 1
            scheduleEnsureOnMain()
        }
    }

    private fun hasDirtyEntries(): Boolean = widgets.any { it.dirty }

    private fun hasWorkPending(): Boolean = hasWaiters || hasDirtyEntries()

    private fun onWidgetMapChanged(entry: WidgetEntry, mapped: Boolean) {
        if (!mapped && tickEntry === entry) {
            detachTick()
            if (hasWorkPending()) {
                scheduleEnsureOnMain()
            }
        } else if (mapped && hasWorkPending()) {
            scheduleEnsureOnMain()
        }
    }

    private fun scheduleEnsureOnMain() {
        if (stopped.load() || tickActive.load()) return
        if (!idleScheduled.compareAndSet(expectedValue = false, newValue = true)) return
        val ref = StableRef.create(this)
        idleSourceId = birch_gtk_idle_add(sharedEnsureIdleCallback, ref.asCPointer(), tickDisposeCallback)
    }

    internal fun ensureScheduledOnMain() {
        idleSourceId = 0u
        idleScheduled.store(false)
        if (stopped.load() || tickId != 0u) return
        if (!hasWorkPending()) return

        val mappedTarget = widgets.firstOrNull { !it.unregistered && (it.mapped || birch_gtk_widget_get_mapped(it.widget) != 0) }
        if (mappedTarget != null) {
            mappedTarget.mapped = true
            tickEntry = mappedTarget
            tickActive.store(true)
            val ref = StableRef.create(this)
            val id = birch_gtk_widget_add_tick_callback(
                mappedTarget.widget,
                sharedTickCallback,
                ref.asCPointer(),
                tickDisposeCallback,
            )
            tickId = id
            if (id == 0u) {
                tickEntry = null
                tickActive.store(false)
            }
            return
        }

        // No mapped widget yet (headless or hidden tab): drain one recomposition pass
        // if budgeted and flush dirty CSS/layout updates without spinning an animation loop.
        if (hasWaiters && unmappedPulseBudget > 0) {
            unmappedPulseBudget--
            isPulsing = true
            try {
                pulse(birch_gtk_monotonic_time_nanos())
            } finally {
                isPulsing = false
            }
        }
        if (hasDirtyEntries()) {
            for (entry in widgets.toList()) {
                if (!entry.unregistered && entry.dirty) {
                    entry.dirty = false
                    entry.onAfterPulse()
                }
            }
        }
    }

    internal fun onTick(frameClock: CPointer<GdkFrameClock>?): Boolean {
        if (stopped.load()) {
            tickId = 0u
            tickEntry = null
            tickActive.store(false)
            return false
        }
        val currentTarget = tickEntry
        if (currentTarget == null || currentTarget.unregistered || !currentTarget.mapped) {
            tickId = 0u
            tickEntry = null
            tickActive.store(false)
            if (hasWorkPending()) scheduleEnsureOnMain()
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

        isPulsing = true
        try {
            pulse(nowNanos)
        } finally {
            isPulsing = false
        }
        for (entry in widgets.toList()) {
            if (!entry.unregistered && entry.dirty) {
                entry.dirty = false
                entry.onAfterPulse()
            }
        }

        val mappedStillValid = currentTarget.mapped && !currentTarget.unregistered
        val keepGoing = !stopped.load() && mappedStillValid && hasWorkPending()
        if (!keepGoing) {
            tickId = 0u
            tickEntry = null
            lastFrameNanos = -1L
            tickActive.store(false)
            if (!stopped.load() && hasWorkPending()) {
                scheduleEnsureOnMain()
            }
        }
        return keepGoing
    }

    private fun detachTick() {
        val id = tickId
        val target = tickEntry
        tickId = 0u
        tickEntry = null
        tickActive.store(false)
        lastFrameNanos = -1L
        if (id != 0u && target != null) {
            birch_gtk_widget_remove_tick_callback(target.widget, id)
        }
    }

    fun stop() {
        stopped.store(true)
        idleScheduled.store(false)
        val pendingIdle = idleSourceId
        idleSourceId = 0u
        if (pendingIdle != 0u) {
            birch_gtk_source_remove(pendingIdle)
        }
        detachTick()
        for (entry in widgets.toList()) {
            unregisterWidget(entry)
        }
        widgets.clear()
    }
}
