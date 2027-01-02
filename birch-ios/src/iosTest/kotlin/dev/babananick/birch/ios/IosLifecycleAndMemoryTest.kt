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
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
import dev.babananick.birch.ios.swiftui.SwiftUIKitWidgetFactory
import dev.babananick.birch.ios.swiftui.SwiftUINode
import dev.babananick.birch.ios.swiftui.SwiftUIPeer
import dev.babananick.birch.ios.swiftui.disposeSwiftUIPeer
import dev.babananick.birch.ios.swiftui.swiftNode
import dev.babananick.birch.test.RendererContractHarness
import dev.babananick.birch.test.RendererContractTest
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.cValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIScrollView
import platform.UIKit.UISemanticContentAttributeForceRightToLeft
import platform.UIKit.UIStackView
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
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
    val updatedNodes = mutableListOf<SwiftUINode>()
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
    override fun didUpdate(node: SwiftUINode) {
        updatedNodes += node
        ops += "update"
    }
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

    override fun createRoot(): BirchRootNode = track(delegate.createRoot())
    override fun createNode(kind: BirchNodeKind): BirchNode = track(delegate.createNode(kind))
    override fun createLazyList(): BirchLazyListNode = track(delegate.createLazyList())
    override fun createPeer(kind: BirchNodeKind): BirchPeer? = delegate.createPeer(kind)

    fun verifyAllDisposed() {
        for (ref in tracked) {
            val node = ref.get() ?: continue
            val disposed = when (val p = node.peer) {
                is UIKitPeer -> p.isDisposed
                is SwiftUIPeer -> p.isDisposed
                else -> error("Unexpected iOS peer type: ${p?.let { it::class.simpleName }}")
            }
            assertTrue(disposed, "Expected iOS peer for ${node.kind} to be disposed")
        }
        tracked.clear()
    }
}

private fun iosNodeDisposed(node: BirchNode): Boolean? = when (val p = node.peer) {
    is UIKitPeer -> p.isDisposed
    is SwiftUIPeer -> p.isDisposed
    else -> null
}

private fun iosDisposeRoot(root: BirchRootNode) {
    root.disposeUIKitPeer()
    root.disposeSwiftUIPeer()
}

private fun iosDisposeExtra(node: BirchNode) {
    node.disposeUIKitPeer()
    node.disposeSwiftUIPeer()
}

class UIKitRendererContractTest : RendererContractTest() {
    override fun createHarness(): RendererContractHarness {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        return StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
    }

    @Test
    fun subtreeInsertedIntoMountedRtlStackKeepsPhysicalPaddingOnTheLeft() {
        val harness = createHarness()
        val root = harness.root.uiKitView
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
            val innerView = harness.root.childAt(0).childAt(0).uiKitView
            assertEquals(window, innerView.window)
            innerView.layoutMargins.useContents {
                assertEquals(5.0, left)
                assertEquals(12.0, right)
            }
            root.layoutIfNeeded()
            innerView.layoutMargins.useContents {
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
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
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
            val scrollView = harness.root.childAt(0).uiKitView as UIScrollView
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
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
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
            val dialogPeer = col.childAt(0).peer as UIKitOverlayPeer
            val rootView = harness.root.uiKitView
            assertTrue(dialogPeer.view.hidden, "Inline placeholder view should remain hidden")
            assertTrue(dialogPeer.scrimView.superview === rootView)
            assertTrue(dialogPeer.surfaceStack.superview === rootView)

            dialogPeer.simulateScrimTap()
            assertEquals(1, dismissCount)
            harness.pump()
            assertNull(dialogPeer.scrimView.superview)
            assertNull(dialogPeer.surfaceStack.superview)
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
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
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

    @Test
    fun uikitBoxPeerKeepsConstraintsStableOnPaddingOrScaleOnlyUpdate() {
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        var pad by mutableStateOf(4)
        var scaleVal by mutableStateOf(1f)
        var growChild by mutableStateOf(false)
        try {
            harness.setContent {
                Box(modifier = Modifier.size(200.dp, 200.dp), alignment = Alignment2D.Center) {
                    val base = if (growChild) Modifier.grow(1f) else Modifier
                    Text("Hi", modifier = base.padding(pad.dp).scale(scaleVal))
                }
            }
            val boxView = harness.root.childAt(0).uiKitView
            val initialConstraints = boxView.constraints.toList()
            assertTrue(initialConstraints.isNotEmpty())

            // Changing only padding and scale must reuse the existing placement constraints.
            pad = 12
            scaleVal = 1.5f
            harness.pump()
            val afterPadScale = boxView.constraints.toList()
            assertEquals(initialConstraints.size, afterPadScale.size)
            assertTrue(
                initialConstraints.all { prev -> afterPadScale.any { it === prev } },
                "Expected Box placement constraints to stay intact on padding/scale-only child update",
            )

            // Switching child to grow(1f) must rebuild placement constraints to fill all 4 edges.
            growChild = true
            harness.pump()
            val afterGrow = boxView.constraints.toList()
            assertEquals(initialConstraints.size + 2, afterGrow.size)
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
            onClickButton = { it.swiftNode.performClick() },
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
            onClickButton = { it.swiftNode.performClick() },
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
    fun swiftuiBridgePushesDialogSnapshotAndFiresDidDispose() {
        val bridge = RecordingSwiftUIBridge()
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(bridge))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { it.swiftNode.performClick() },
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
            val dialogSwift = harness.root.childAt(0).childAt(0).swiftNode
            assertEquals(SwiftUINode.KIND_DIALOG, dialogSwift.kind)
            assertTrue(dialogSwift.overlayPresented)

            dialogSwift.performDismiss(OverlayDismissReason.OutsideClick.ordinal)
            assertTrue(dismissed)
            harness.pump()
            assertTrue(dialogSwift in bridge.disposedNodes)
        } finally {
            harness.dispose()
        }
        harness.afterDisposeVerify()
    }

    @Test
    fun swiftUiLazyListAndCallbackOnlyUpdatesAvoidSpuriousBridgeUpdates() {
        val bridge = RecordingSwiftUIBridge()
        val factory = TrackingIosWidgetFactory(SwiftUIKitWidgetFactory(bridge))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { it.swiftNode.performClick() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
        var count by mutableStateOf(0)
        var itemCount by mutableStateOf(5)
        var tappedWith = -1
        try {
            harness.setContent {
                Column {
                    Text("Counter $count")
                    Button(onClick = { tappedWith = count }) {
                        Text("Tap")
                    }
                    LazyColumn(modifier = Modifier.size(200.dp, 120.dp)) {
                        items(itemCount, key = { it }) { idx -> Text("Row $idx") }
                    }
                }
            }
            val col = harness.root.childAt(0)
            val buttonSwift = col.childAt(1).swiftNode
            val lazyNode = col.childAt(2) as BirchLazyListNode
            val lazySwift = lazyNode.swiftNode

            bridge.updatedNodes.clear()
            count = 1
            harness.pump()
            lazyNode.onCommitted()
            assertFalse(
                lazySwift in bridge.updatedNodes,
                "Unchanged LazyList must not emit spurious didUpdate on parent recomposition or commit",
            )
            assertFalse(
                buttonSwift in bridge.updatedNodes,
                "Callback-only Button recomposition must not emit bridge didUpdate",
            )
            buttonSwift.performClick()
            assertEquals(1, tappedWith, "Updated click closure must fire even without bridge didUpdate")

            bridge.updatedNodes.clear()
            itemCount = 6
            harness.pump()
            assertEquals(
                1,
                bridge.updatedNodes.count { it === lazySwift },
                "Item count change must emit exactly one LazyList didUpdate (no duplicate onCommitted update)",
            )
            assertEquals(6, lazySwift.lazyItemCount)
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
        val factory = TrackingIosWidgetFactory(UIKitWidgetFactory(UIKitSlotRegistry()))
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it.peer as UIKitControlPeer).simulateTap() },
            nodeDisposedState = ::iosNodeDisposed,
            extraDisposeNode = ::iosDisposeExtra,
            onDisposeRoot = ::iosDisposeRoot,
            afterDisposeHook = { factory.verifyAllDisposed() },
        )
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
            onClickButton = { it.swiftNode.performClick() },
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
