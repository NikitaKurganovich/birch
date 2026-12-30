@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.BirchTextNode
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
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import platform.posix.getenv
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
 * [GtkWidgetNode] so tests can inspect C-level refcounts (`birch_gtk_object_ref_count`) and
 * parent pointers safely after teardown without adding tracking code to production `nativeMain`.
 */
internal class TrackingGtkWidgetFactory(
    private val delegate: GtkWidgetFactory,
) : WidgetFactory {
    private val trackedNodes = linkedSetOf<GtkWidgetNode>()
    private val guardReffedWidgets = linkedSetOf<CPointer<GtkWidget>>()

    private fun <T> track(node: T): T where T : BirchNode, T : GtkWidgetNode {
        if (trackedNodes.add(node)) {
            val w = node.widget
            birch_gtk_object_ref(w)
            guardReffedWidgets.add(w)
        }
        return node
    }

    override fun root(): BirchRootNode = track(delegate.rootNode)
    override fun box(): BirchBoxNode = track(delegate.box() as GtkBoxNode)
    override fun column(): BirchColumnNode = track(delegate.column() as GtkColumnNode)
    override fun row(): BirchRowNode = track(delegate.row() as GtkRowNode)
    override fun scrollColumn(): BirchScrollNode = track(delegate.scrollColumn() as GtkScrollNode)
    override fun layout(): BirchLayoutNode = track(delegate.layout() as GtkLayoutNode)
    override fun flowRow(): BirchFlowRowNode = track(delegate.flowRow() as GtkFlowRowNode)
    override fun flowColumn(): BirchFlowColumnNode = track(delegate.flowColumn() as GtkFlowColumnNode)
    override fun lazyList(): BirchLazyListNode = track(delegate.lazyList() as GtkLazyListNode)
    override fun text(): BirchTextNode = track(delegate.text() as GtkTextNode)
    // A text field can replace its native widget, so its tests guard the current editor explicitly.
    override fun textField(): BirchTextFieldNode = delegate.textField()
    override fun button(): BirchButtonNode = track(delegate.button() as GtkButtonNode)
    override fun switch(): BirchSwitchNode = track(delegate.switch() as GtkSwitchNode)
    override fun checkbox(): BirchCheckboxNode = track(delegate.checkbox() as GtkCheckboxNode)
    override fun radioButton(): BirchRadioButtonNode = track(delegate.radioButton() as GtkRadioButtonNode)
    override fun spacer(): BirchSpacerNode = track(delegate.spacer() as GtkSpacerNode)
    override fun host(): BirchHostNode = track(delegate.host() as GtkHostNode)
    override fun dialog(): BirchDialogNode = track(delegate.dialog() as GtkDialogNode)
    override fun bottomSheet(): BirchBottomSheetNode = track(delegate.bottomSheet() as GtkBottomSheetNode)
    override fun popup(): BirchPopupNode = track(delegate.popup() as GtkPopupNode)
    override fun image(): dev.babananick.birch.core.image.BirchImageNode = track(delegate.image() as GtkImageNode)

    /**
     * Asserts every created GTK node was disposed, unparented, and dropped to `ref_count == 1`
     * (this helper's test guard ref only), then releases guard refs.
     */
    fun verifyAllDisposedAndReleaseGuards() {
        val snapshot = trackedNodes.toList()
        try {
            for (node in snapshot) {
                assertTrue(node.isDisposed, "Expected GTK nodeId=${node.nodeId} to be disposed")
                assertNull(
                    birch_gtk_widget_get_parent(node.widget),
                    "Expected GTK nodeId=${node.nodeId} to be unparented after teardown",
                )
                assertEquals(
                    1u,
                    birch_gtk_object_ref_count(node.widget),
                    "Expected GTK refcount==1 (test guard ref only) for nodeId=${node.nodeId}",
                )
            }
        } finally {
            releaseGuardsBestEffort()
        }
    }

    fun releaseGuardsBestEffort() {
        trackedNodes.clear()
        for (w in guardReffedWidgets) {
            birch_gtk_object_unref(w)
        }
        guardReffedWidgets.clear()
    }
}
