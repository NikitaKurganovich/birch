@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
import dev.babananick.birch.ios.swiftui.SwiftUIButtonPeer
import dev.babananick.birch.ios.swiftui.SwiftUIDialogPeer
import dev.babananick.birch.ios.swiftui.SwiftUIKitWidgetFactory
import dev.babananick.birch.ios.swiftui.SwiftUINode
import dev.babananick.birch.ios.swiftui.SwiftUIPeerOwner
import dev.babananick.birch.test.RendererContractHarness
import dev.babananick.birch.test.RendererContractTest
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.cValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIScrollView
import platform.UIKit.UISemanticContentAttributeForceRightToLeft
import platform.UIKit.UIStackView
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosHostRetirementTest {
    @Test
    fun retiredHostDoesNotRetainLateSlot() {
        var retired = false
        val registry = UIKitSlotRegistry()
        val handle = object : BirchScreenHandle<Unit> {
            override fun update(props: Unit) = Unit
            override fun setTheme(theme: BirchTheme?) = Unit
            override fun setDeviceTheme(theme: DeviceTheme?) = Unit
            override fun dispatchBack() = false
            override fun dispose() { retired = true; registry.clear() }
        }
        val host = BirchIosHost(UIView(frame = cValue<CGRect> {}), handle, registry) { retired }
        host.setSlot("slot", UIView(frame = cValue<CGRect> {}))
        assertTrue(registry.resolveView("slot") != null)
        host.dispose()
        host.setSlot("slot", UIView(frame = cValue<CGRect> {}))
        assertNull(registry.resolveView("slot"))
    }
}

private class RecordingSwiftUIBridge : SwiftUIBridge {
    val container = UIView(frame = cValue<CGRect> {})
    val ops = mutableListOf<String>()
    val createdNodes = mutableSetOf<SwiftUINode>()
    val disposedNodes = mutableSetOf<SwiftUINode>()

    override fun rootContainerView(): UIView = container
    override fun didCreate(node: SwiftUINode) {
        createdNodes += node
        ops += "create"
    }
    override fun didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int) {
        assertTrue(parent in createdNodes, "Parent SwiftUINode must be created before didAttach")
        assertTrue(child in createdNodes, "Child SwiftUINode must be created before didAttach")
        ops += "attach@$index"
    }
    override fun didRemoveChildren(parent: SwiftUINode, index: Int, count: Int) { ops += "remove@$index:$count" }
    override fun didMoveChildren(parent: SwiftUINode, from: Int, to: Int, count: Int) { ops += "move@$from>$to:$count" }
    override fun didUpdate(node: SwiftUINode) { ops += "update" }
    override fun didDispose(node: SwiftUINode) {
        disposedNodes += node
        ops += "dispose"
    }
}

/**
 * Test-only [WidgetFactory] wrapper tracking created UIKit/SwiftUI peers in `iosTest` without
 * keeping any test counters in production `iosMain`.
 */
private class TrackingIosWidgetFactory(
    private val delegate: WidgetFactory,
) : WidgetFactory {
    // Store WeakReferences so the test factory never pins unmounted nodes in memory.
    private val tracked = mutableListOf<WeakReference<BirchNode>>()

    private fun <T : BirchNode> track(node: T): T {
        tracked.add(WeakReference(node))
        return node
    }

    override fun root(): BirchRootNode = track(delegate.root())
    override fun box(): BirchBoxNode = track(delegate.box())
    override fun column(): BirchColumnNode = track(delegate.column())
    override fun row(): BirchRowNode = track(delegate.row())
    override fun scrollColumn(): BirchScrollNode = track(delegate.scrollColumn())
    override fun flowRow(): BirchFlowRowNode = track(delegate.flowRow())
    override fun flowColumn(): BirchFlowColumnNode = track(delegate.flowColumn())
    override fun lazyList(): BirchLazyListNode = track(delegate.lazyList())
    override fun text(): BirchTextNode = track(delegate.text())
    override fun button(): BirchButtonNode = track(delegate.button())
    override fun switch(): BirchSwitchNode = track(delegate.switch())
    override fun checkbox(): BirchCheckboxNode = track(delegate.checkbox())
    override fun radioButton(): BirchRadioButtonNode = track(delegate.radioButton())
    override fun spacer(): BirchSpacerNode = track(delegate.spacer())
    override fun host(): BirchHostNode = track(delegate.host())
    override fun image(): BirchImageNode = track(delegate.image())
    override fun dialog(): BirchDialogNode = track(delegate.dialog())
    override fun bottomSheet(): BirchBottomSheetNode = track(delegate.bottomSheet())
    override fun popup(): BirchPopupNode = track(delegate.popup())

    fun verifyAllDisposed() {
        for (ref in tracked) {
            val node = ref.get() ?: continue
            val disposed = when (node) {
                is UIKitPeer -> node.isDisposed
                is SwiftUIPeerOwner -> node.isDisposed
                else -> error("Unexpected iOS node type: ${node::class.simpleName}")
            }
            assertTrue(disposed, "Expected iOS peer ${node::class.simpleName} to be disposed")
        }
        tracked.clear()
    }
}

private fun iosNodeDisposed(node: BirchNode): Boolean? = when (node) {
    is UIKitPeer -> node.isDisposed
    is SwiftUIPeerOwner -> node.isDisposed
    else -> null
}

private fun iosDisposeRoot(root: BirchRootNode) {
    (root as? UIKitPeer)?.disposePeer()
    (root as? SwiftUIPeerOwner)?.disposePeer()
}

private fun iosDisposeExtra(node: BirchNode) {
    (node as? UIKitPeer)?.disposePeer()
    (node as? SwiftUIPeerOwner)?.disposePeer()
}

class UIKitRendererContractTest : RendererContractTest() {
    @Test
    fun sizeChangesReuseBirchConstraintsAndLeaveHostConstraintsActive() {
        val label = UIKitTextNode()
        val hostMinimum = label.view.widthAnchor.constraintGreaterThanOrEqualToConstant(10.0)
        hostMinimum.active = true
        fun dimensions() = label.view.constraints.filterIsInstance<NSLayoutConstraint>()
            .filter { it.firstItem == label.view && it.secondItem == null && it != hostMinimum }
        try {
            label.modifier = Modifier.size(30.dp, 40.dp)
            val width = dimensions().single { it.constant == 30.0 }
            val height = dimensions().single { it.constant == 40.0 }
            label.onInserted()
            label.modifier = Modifier.size(50.dp, 60.dp)
            assertEquals(setOf(width, height), dimensions().toSet())
            assertEquals(50.0, width.constant)
            assertEquals(60.0, height.constant)
            label.modifier = Modifier
            assertTrue(dimensions().isEmpty())
            assertTrue(hostMinimum.active)
        } finally {
            hostMinimum.active = false
            label.disposePeer()
            label.disposePeer()
        }
    }

    override fun createHarness(): RendererContractHarness {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        return StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as UIKitButtonNode).tapSink.tap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
    }

    @Test
    fun subtreeInsertedIntoMountedRtlStackKeepsPhysicalPaddingOnTheLeft() {
        val harness = createHarness()
        val root = (harness.root as UIKitRootNode).view
        val window = UIWindow(frame = CGRectMake(0.0, 0.0, 320.0, 480.0))
        try {
            root.semanticContentAttribute = UISemanticContentAttributeForceRightToLeft
            root.setFrame(window.bounds)
            window.addSubview(root)
            root.layoutIfNeeded()

            harness.setContent {
                Column {
                    Column(modifier = Modifier.padding(start = 12.dp).absolutePadding(left = 5.dp)) {}
                }
            }
            val inner = harness.root.childAt(0).childAt(0) as UIKitColumnNode
            assertEquals(window, inner.view.window)
            inner.view.layoutMargins.useContents {
                assertEquals(5.0, left)
                assertEquals(12.0, right)
            }
            root.layoutIfNeeded()
            inner.view.layoutMargins.useContents {
                assertEquals(5.0, left)
                assertEquals(12.0, right)
            }
        } finally {
            root.removeFromSuperview()
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }

    @Test
    fun uikitScrollNodeUsesLayoutGuidesAndAppliesPaddingWithoutZeroFrameSync() {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as UIKitButtonNode).tapSink.tap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        try {
            harness.setContent {
                ScrollableColumn(modifier = Modifier.size(200.dp, 300.dp).padding(16.dp)) {
                    Text("Inside ScrollableColumn")
                }
            }
            val scrollNode = harness.root.childAt(0) as UIKitScrollNode
            val scrollView = scrollNode.view as UIScrollView
            assertTrue(scrollView.constraints.isNotEmpty(), "Expected layout guide constraints on UIScrollView")
            assertEquals(1, scrollView.subviews.count { it is UIStackView })
        } finally {
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }

    @Test
    fun uikitDialogMountsNestedOverlayOnRootDismissesAndDetachesCleanly() {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as UIKitButtonNode).tapSink.tap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        var visible by mutableStateOf(true)
        var dismissCount = 0
        try {
            harness.setContent {
                Column {
                    if (visible) {
                        BasicDialog(
                            visible = visible,
                            onDismissRequest = {
                                dismissCount += 1
                                visible = false
                            },
                        ) {
                            Text("Hello iOS Dialog")
                        }
                    }
                }
            }
            val col = harness.root.childAt(0)
            val dialog = col.childAt(0) as UIKitDialogNode
            val rootView = (harness.root as UIKitRootNode).view
            assertTrue(dialog.view.hidden, "Inline placeholder view should remain hidden")
            assertTrue(dialog.support.scrimView.superview === rootView)
            assertTrue(dialog.support.surfaceStack.superview === rootView)

            dialog.support.tapSink.onScrimTap()
            assertEquals(1, dismissCount)
            harness.pump()
            assertNull(dialog.support.scrimView.superview)
            assertNull(dialog.support.surfaceStack.superview)
        } finally {
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }

    @Test
    fun uikitLazyListHandlesLayoutAndDisposalSafely() {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as UIKitButtonNode).tapSink.tap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        var count by mutableStateOf(12)
        try {
            harness.setContent {
                LazyColumn(modifier = Modifier.size(240.dp, 320.dp).padding(12.dp)) {
                    items(count, key = { it }) { idx -> Text("Row $idx") }
                }
            }
            val listNode = harness.root.childAt(0) as UIKitLazyListNode
            assertFalse(listNode.isDisposed)
            count = 5
            harness.pump()
            assertEquals(5, listNode.viewport.itemCount)
        } finally {
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }
}

class SwiftUiBridgeContractTest : RendererContractTest() {
    override fun createHarness(): RendererContractHarness {
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(RecordingSwiftUIBridge()))
        return StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as SwiftUIButtonPeer).swift.performClick() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
    }

    @Test
    fun swiftuiBridgeEmitsIncrementalMoveAndRemovalCallbacks() {
        val bridge = RecordingSwiftUIBridge()
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(bridge))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as SwiftUIButtonPeer).swift.performClick() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        try {
            var items by mutableStateOf(listOf("1", "2", "3"))
            harness.setContent {
                Column {
                    for (item in items) {
                        key(item) { Text(item) }
                    }
                }
            }
            items = listOf("3", "1", "2")
            assertEquals(1, harness.pump())
            assertTrue(bridge.ops.any { it.startsWith("move@") })
            assertEquals("create", bridge.ops.first())
            harness.dispose()
            assertTrue("dispose" in bridge.ops)
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun swiftuiOverlaysKeepTypeSpecificValuesAndUseTheLatestDismissHandler() {
        val bridge = RecordingSwiftUIBridge()
        val factory = SwiftUIKitWidgetFactory(bridge)
        val dialog = factory.dialog().apply { modal = false }
        val sheet = factory.bottomSheet().apply { detent = BottomSheetDetent.Expanded }
        val popup = factory.popup().apply {
            focusable = false
            offsetX = (-12).dp
            offsetY = 8.dp
        }
        for (node in listOf(dialog, sheet, popup)) {
            val snapshot = (node as SwiftUIPeerOwner).swift
            node.presented = true
            node.onDismissRequest = { error("stale dismiss handler") }
            var requests = 0
            node.onDismissRequest = { requests++ }
            node.onInserted()
            assertTrue(snapshot.overlayPresented)
            assertEquals(node === sheet, snapshot.overlayModal)
            if (node === sheet) assertEquals(BottomSheetDetent.Expanded.ordinal, snapshot.overlayDetent)
            if (node === popup) {
                assertEquals(-12.0, snapshot.overlayOffsetX)
                assertEquals(8.0, snapshot.overlayOffsetY)
            }
            node.onDeactivate()
            snapshot.performDismiss(OverlayDismissReason.OutsideClick.ordinal)
            assertEquals(0, requests)
            node.onReuse()
            snapshot.performDismiss(OverlayDismissReason.OutsideClick.ordinal)
            assertEquals(1, requests)
            node.onRelease()
            node.onRelease()
            snapshot.performDismiss(OverlayDismissReason.OutsideClick.ordinal)
            assertEquals(1, requests)
            assertTrue(snapshot in bridge.disposedNodes)
        }
        (factory.root() as SwiftUIPeerOwner).disposePeer()
    }

    @Test
    fun swiftuiBridgePushesDialogSnapshotAndFiresDidDispose() {
        val bridge = RecordingSwiftUIBridge()
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(bridge))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as SwiftUIButtonPeer).swift.performClick() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        var showDialog by mutableStateOf(true)
        var dismissed = false
        try {
            harness.setContent {
                Column {
                    if (showDialog) {
                        BasicDialog(
                            visible = showDialog,
                            onDismissRequest = {
                                dismissed = true
                                showDialog = false
                            },
                        ) {
                            Text("SwiftUI Dialog")
                        }
                    }
                }
            }
            val dialogPeer = harness.root.childAt(0).childAt(0) as SwiftUIDialogPeer
            assertEquals(SwiftUINode.KIND_DIALOG, dialogPeer.swift.kind)
            assertTrue(dialogPeer.swift.overlayPresented)

            dialogPeer.swift.performDismiss(OverlayDismissReason.OutsideClick.ordinal)
            assertTrue(dismissed)
            harness.pump()
            assertTrue(dialogPeer.swift in bridge.disposedNodes)
        } finally {
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }
}

class IosMemoryLeakTest {

    private fun awaitCollectedWithObjCInterop(refs: List<WeakReference<*>>, label: String) {
        // Two passes handle Obj-C interop: cycle 1 sweeps unreachable Kotlin nodes and enqueues
        // their Obj-C peers for release, which can unroot weak/target wrappers swept in cycle 2.
        repeat(2) {
            GC.collect()
            if (refs.all { it.get() == null }) return
        }
        val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
        assertEquals(
            0,
            aliveIndices.size,
            "$label: expected all WeakReferences to be collected, alive indices=$aliveIndices",
        )
    }

    private fun mountUIKitAndDisposeWeakRefs(): List<WeakReference<BirchNode>> = autoreleasepool {
        val harness = UIKitRendererContractTest().let {
            val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
            StandaloneRendererHarness(
                factory = factory,
                onClickButton = { (it as UIKitButtonNode).tapSink.tap() },
                nodeDisposedState = ::iosNodeDisposed,
                extraDisposeNode = ::iosDisposeExtra,
                onDisposeRoot = ::iosDisposeRoot,
                afterDisposeHook = { factory.verifyAllDisposed() },
            )
        }
        harness.setContent {
            Column {
                Row {
                    Button(onClick = {}) { Text("Weak UIKit") }
                    Host(spec = "uikit-slot")
                }
                LazyColumn(modifier = Modifier.size(200.dp, 120.dp)) {
                    items(6, key = { it }) { Text("Item $it") }
                }
            }
        }
        val col = harness.root.childAt(0)
        val row = col.childAt(0)
        val btn = row.childAt(0)
        val txt = btn.childAt(0)
        val host = row.childAt(1)
        val lazy = col.childAt(1)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(row),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference(host),
            WeakReference(lazy),
        )
        harness.dispose()
        harness.afterDisposeVerify()
        refs
    }

    private fun mountSwiftUiAndDisposeWeakRefs(): List<WeakReference<BirchNode>> = autoreleasepool {
        val bridge = RecordingSwiftUIBridge()
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(bridge))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as SwiftUIButtonPeer).swift.performClick() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        harness.setContent {
            Column {
                Button(onClick = {}) { Text("Weak SwiftUI") }
            }
        }
        val col = harness.root.childAt(0)
        val btn = col.childAt(0)
        val txt = btn.childAt(0)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(btn),
            WeakReference(txt),
        )
        harness.dispose()
        harness.afterDisposeVerify()
        refs
    }

    @Test
    fun unmountedAndDisposedIosNodesAreGarbageCollectedWithZeroLeaks() {
        val uikitRefs = mountUIKitAndDisposeWeakRefs()
        awaitCollectedWithObjCInterop(uikitRefs, "UIKit root dispose")

        val swiftuiRefs = mountSwiftUiAndDisposeWeakRefs()
        awaitCollectedWithObjCInterop(swiftuiRefs, "SwiftUI root dispose")
    }
}
