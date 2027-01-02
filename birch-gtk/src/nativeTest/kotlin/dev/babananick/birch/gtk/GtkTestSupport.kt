@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_init_check
import dev.babananick.birch.gtk.cinterop.birch_gtk_main_context_iteration
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_count
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.toKString
import platform.posix.getenv
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun requireGtkDisplay(): Boolean {
    val initialized = birch_gtk_init_check() != 0
    if (!initialized) {
        val required = getenv("BIRCH_REQUIRE_GTK_DISPLAY")?.toKString() == "1"
        if (required) {
            throw AssertionError(
                "BIRCH_REQUIRE_GTK_DISPLAY=1 is set, but birch_gtk_init_check() returned 0 (no GTK display available)",
            )
        }
    }
    return initialized
}

internal fun drainGtkLoop(maxIterations: Int = 64) {
    var remaining = maxIterations
    while (remaining > 0 && birch_gtk_main_context_iteration(0) != 0) {
        remaining--
    }
}

internal fun awaitCollectedSinglePass(refs: List<WeakReference<*>>, label: String) {
    // Drain GLib idle/destroy notifications so GDestroyNotify disposes native StableRefs first.
    drainGtkLoop()
    GC.collect()
    val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
    assertEquals(
        0,
        aliveIndices.size,
        "$label: expected all WeakReferences to be collected in single GC pass, alive indices=$aliveIndices",
    )
}

internal class GtkTestFrameClock : FramePulseClock() {
    private var nowNanos: Long = 0L

    fun pump(steps: Int = 2, stepNanos: Long = 16_666_666L) {
        repeat(steps) {
            drainGtkLoop()
            nowNanos += stepNanos
            pulse(nowNanos)
            drainGtkLoop()
        }
    }
}

/**
 * Test-only [WidgetFactory] wrapper that retains a guard `g_object_ref` on every created
 * [GtkPeer] so tests can inspect C-level refcounts (`birch_gtk_object_ref_count`) and
 * parent pointers safely after teardown without adding tracking code to production `nativeMain`.
 */
internal class TrackingGtkWidgetFactory(
    private val delegate: GtkWidgetFactory,
) : WidgetFactory {
    private val trackedPeers = linkedSetOf<GtkPeer>()
    private val guardReffedWidgets = linkedSetOf<CPointer<GtkWidget>>()

    private fun <T : BirchNode> track(node: T): T {
        val peer = node.gtkPeer
        if (trackedPeers.add(peer)) {
            val w = peer.widget
            birch_gtk_object_ref(w)
            guardReffedWidgets.add(w)
        }
        return node
    }

    override fun createRoot(): BirchRootNode = track(delegate.rootNode)
    override fun createNode(kind: BirchNodeKind): BirchNode = track(delegate.createNode(kind))
    override fun createLazyList(): BirchLazyListNode = track(delegate.createLazyList())
    override fun createPeer(kind: BirchNodeKind): BirchPeer = delegate.createPeer(kind)

    /**
     * Asserts every created GTK peer was disposed, unparented, and dropped to `ref_count == 1`
     * (this helper's test guard ref only), then releases guard refs.
     */
    fun verifyAllDisposedAndReleaseGuards() {
        val snapshot = trackedPeers.toList()
        try {
            for (peer in snapshot) {
                assertTrue(peer.isDisposed, "Expected GTK nodeId=${peer.nodeId} to be disposed")
                assertNull(
                    birch_gtk_widget_get_parent(peer.widget),
                    "Expected GTK nodeId=${peer.nodeId} to be unparented after teardown",
                )
                assertEquals(
                    1u,
                    birch_gtk_object_ref_count(peer.widget),
                    "Expected GTK refcount==1 (test guard ref only) for nodeId=${peer.nodeId}",
                )
            }
        } finally {
            releaseGuardsBestEffort()
        }
    }

    fun releaseGuardsBestEffort() {
        trackedPeers.clear()
        for (w in guardReffedWidgets) {
            birch_gtk_object_unref(w)
        }
        guardReffedWidgets.clear()
    }
}
