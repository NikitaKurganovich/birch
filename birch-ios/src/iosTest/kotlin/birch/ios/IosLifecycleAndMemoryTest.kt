@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Text
import birch.ios.swiftui.SwiftUIBridge
import birch.ios.swiftui.SwiftUIButtonPeer
import birch.ios.swiftui.SwiftUIKitWidgetFactory
import birch.ios.swiftui.SwiftUINode
import birch.ios.swiftui.SwiftUIPeerOwner
import birch.test.RendererContractHarness
import birch.test.RendererContractTest
import birch.test.StandaloneRendererHarness
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.cValue
import platform.CoreGraphics.CGRect
import platform.UIKit.UIView
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class RecordingSwiftUIBridge : SwiftUIBridge {
    val container = UIView(frame = cValue<CGRect> {})
    val ops = mutableListOf<String>()

    override fun rootContainerView(): UIView = container
    override fun didCreate(node: SwiftUINode) { ops += "create" }
    override fun didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int) { ops += "attach@$index" }
    override fun didRemoveChildren(parent: SwiftUINode, index: Int, count: Int) { ops += "remove@$index:$count" }
    override fun didMoveChildren(parent: SwiftUINode, from: Int, to: Int, count: Int) { ops += "move@$from>$to:$count" }
    override fun didUpdate(node: SwiftUINode) { ops += "update" }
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
    override fun lazyList(): BirchLazyListNode = track(delegate.lazyList())
    override fun text(): BirchTextNode = track(delegate.text())
    override fun button(): BirchButtonNode = track(delegate.button())
    override fun switch(): BirchSwitchNode = track(delegate.switch())
    override fun checkbox(): BirchCheckboxNode = track(delegate.checkbox())
    override fun radioButton(): BirchRadioButtonNode = track(delegate.radioButton())
    override fun spacer(): BirchSpacerNode = track(delegate.spacer())
    override fun host(): BirchHostNode = track(delegate.host())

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
            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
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
