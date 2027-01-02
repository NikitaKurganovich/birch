package dev.babananick.birch.interop

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class InteropManualFrameClock : MonotonicFrameClock {
    private val channel = Channel<Long>(Channel.UNLIMITED)
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(channel.receive())
    suspend fun sendFrame(nanos: Long = 0L) {
        channel.send(nanos)
    }
}

private class InteropTestWidgetFactory : WidgetFactory

private class InteropBudgetClock : FramePulseClock() {
    private var nanos = 0L
    val hasPendingWaiter: Boolean get() = hasWaiters

    fun pumpFrames(maxFrames: Int = 10): Int {
        var count = 0
        while (hasWaiters) {
            if (count >= maxFrames) {
                throw AssertionError("Interop recomposition exceeded frame budget ($maxFrames)")
            }
            nanos += 16_000_000L
            pulse(nanos)
            count++
        }
        return count
    }
}

private class InteropTrackingBackend {
    var activeHandles: Int = 0
    val disposalOrder: MutableList<String> = mutableListOf()
    private var seq = 1
    fun nextTag(kind: String): String = "$kind#${seq++}"
}

private class InteropTrackedPeer(
    private val backend: InteropTrackingBackend,
    kind: BirchNodeKind,
) : BirchPeer {
    val tag: String = backend.nextTag(kind.name)
    var isDisposed: Boolean = false
        private set
    var disposeCount: Int = 0
        private set
    var listenersConnected: Boolean =
        kind == BirchNodeKind.Button || kind.isToggle || kind == BirchNodeKind.Host
        private set

    init {
        backend.activeHandles++
    }

    override fun onRemoved(node: BirchNode) {
        disposePeer(node)
    }

    fun disposePeer(node: BirchNode? = null) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        listenersConnected = false
        backend.activeHandles--
        backend.disposalOrder += tag
        if (node != null) {
            when (node.kind) {
                BirchNodeKind.Button, BirchNodeKind.RadioButton -> node.onClick = null
                BirchNodeKind.Switch, BirchNodeKind.Checkbox -> node.onCheckedChange = null
                BirchNodeKind.Host -> node.spec = null
                BirchNodeKind.LazyList -> (node as? BirchLazyListNode)?.slotManager?.disposeAll()
                else -> Unit
            }
        }
    }
}

private val BirchNode.trackedPeer: InteropTrackedPeer get() = peer as InteropTrackedPeer

private fun BirchNode.simulateTrackedClick(): Boolean {
    val p = trackedPeer
    if (p.isDisposed || !p.listenersConnected || !enabled) return false
    onClick?.invoke()
    return true
}

private class TrackedWidgetFactory(val backend: InteropTrackingBackend) : WidgetFactory {
    override fun createPeer(kind: BirchNodeKind): BirchPeer = InteropTrackedPeer(backend, kind)
}

private data class SampleProps(
    val title: String,
    val slotName: String,
    val confirmOpen: Boolean,
    val innerBackEnabled: Boolean = true,
    val count: Int = 0,
)

private interface SampleEvents {
    fun onAction()
}

class BirchScreenTest {

    @Test
    fun siblingFailureRetiresHandleBeforeDisposeCallback() = runTest {
        val runtime = BirchRuntime(Dispatchers.Unconfined, InteropManualFrameClock())
        var comparisons = 0
        class Props {
            override fun equals(other: Any?): Boolean { comparisons++; return false }
            override fun hashCode(): Int = 0
        }
        lateinit var handle: BirchScreenHandle<Props>
        var disposed = 0
        val screen = BirchScreen<Props, Unit>("survivor") { _, _ -> Text("alive") }
        handle = runtime.mountScreen(screen, InteropTestWidgetFactory(), Props(), Unit, onDispose = {
            disposed++
            handle.update(Props())
            assertFalse(handle.dispatchBack())
        }).handle

        assertFailsWith<IllegalStateException> {
            runtime.mount(InteropTestWidgetFactory()) { error("sibling failed") }
        }
        handle.update(Props())
        handle.setTheme(BirchPresetThemes.Dark)
        handle.setDeviceTheme(DeviceTheme.Dark)
        handle.dispose()
        assertEquals(1, disposed)
        assertEquals(0, comparisons)
    }

    @Test
    fun propUpdatesPreserveRememberStateAndEmitNativeSlot() = runTest {
        val clock = InteropManualFrameClock()
        val hostDeviceTheme = mutableStateOf(DeviceTheme.Light)
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            deviceTheme = hostDeviceTheme,
        )

        val screen = BirchScreen<SampleProps, SampleEvents>("sample") { props, _ ->
            var localClicks by remember { mutableStateOf(0) }
            val currentTheme = LocalBirchTheme.current
            val currentDevice = LocalDeviceTheme.current

            Column {
                Text("${props.title}:$localClicks:$currentDevice:${currentTheme === BirchPresetThemes.Dark}")
                Button(onClick = { localClicks++ }) {
                    Text("inc")
                }
                NativeSlot(props.slotName, modifier = Modifier.padding(8.dp))
            }
        }

        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = InteropTestWidgetFactory(),
            initialProps = SampleProps(title = "Hello", slotName = "billing", confirmOpen = false),
            events = object : SampleEvents {
                override fun onAction() {}
            },
        )

        val col = mounted.mount.rootNode.childAt(0)
        val textNode = col.childAt(0)
        val btnNode = col.childAt(1)
        val hostNode = col.childAt(2)

        assertEquals("Hello:0:Light:false", textNode.text)
        assertEquals(BirchNativeSlotSpec("billing"), hostNode.spec)

        // Mutate internal remember state
        btnNode.onClick?.invoke()
        clock.sendFrame()
        assertEquals("Hello:1:Light:false", textNode.text)

        // Update props, theme, and device theme via handle
        mounted.handle.update(SampleProps(title = "World", slotName = "promo", confirmOpen = false))
        mounted.handle.setTheme(BirchPresetThemes.Dark)
        mounted.handle.setDeviceTheme(DeviceTheme.Dark)
        clock.sendFrame()

        assertEquals("World:1:Dark:true", textNode.text)
        assertEquals(BirchNativeSlotSpec("promo"), hostNode.spec)

        // Clearing overrides restores host device theme and clears theme override
        mounted.handle.setTheme(null)
        mounted.handle.setDeviceTheme(null)
        clock.sendFrame()
        assertEquals("World:1:Light:false", textNode.text)

        mounted.handle.dispose()
        assertFalse(mounted.handle.dispatchBack())
        // Post-dispose calls are safe no-ops
        mounted.handle.update(SampleProps(title = "Ignored", slotName = "x", confirmOpen = false))
        mounted.handle.setTheme(BirchPresetThemes.Light)
        mounted.handle.setDeviceTheme(DeviceTheme.Dark)
        mounted.handle.dispose()
    }

    @Test
    fun backHandlerDispatchesLifoAndRespectsEnabledAndRemoval() = runTest {
        val clock = InteropManualFrameClock()
        val runtime = BirchRuntime(Dispatchers.Unconfined, clock)
        val log = mutableListOf<String>()

        val screen = BirchScreen<SampleProps, SampleEvents>("back-test") { props, _ ->
            BackHandler(enabled = true) {
                log += "outer"
            }
            if (props.confirmOpen) {
                BackHandler(enabled = props.innerBackEnabled) {
                    log += "inner"
                }
            }
            Text("screen")
        }

        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = InteropTestWidgetFactory(),
            initialProps = SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = true),
            events = object : SampleEvents {
                override fun onAction() {}
            },
        )

        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner"), log)

        // Disable inner handler: outer handles back
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = false))
        clock.sendFrame()
        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner", "outer"), log)

        // Re-enable inner, then remove it completely
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = true, innerBackEnabled = true))
        clock.sendFrame()
        mounted.handle.update(SampleProps(title = "t", slotName = "s", confirmOpen = false, innerBackEnabled = true))
        clock.sendFrame()
        assertTrue(mounted.handle.dispatchBack())
        assertEquals(listOf("inner", "outer", "outer"), log)

        mounted.handle.dispose()
        assertFalse(mounted.handle.dispatchBack())
    }

    @Test
    fun staleClosuresAcrossPropUpdatesObserveLatestState() = runTest {
        val clock = InteropBudgetClock()
        val backend = InteropTrackingBackend()
        val factory = TrackedWidgetFactory(backend)
        val runtime = BirchRuntime(Dispatchers.Unconfined, clock)

        var observedButtonCount = -1
        var observedBackCount = -1
        val screen = BirchScreen<SampleProps, SampleEvents>("closure-test") { props, _ ->
            BackHandler(enabled = true) {
                observedBackCount = props.count
            }
            Button(onClick = { observedButtonCount = props.count }) {
                Text("${props.title}:${props.count}")
            }
        }

        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = factory,
            initialProps = SampleProps(title = "S", slotName = "slot", confirmOpen = false, count = 0),
            events = object : SampleEvents { override fun onAction() {} },
        )
        val root = mounted.mount.rootNode
        val initialBtn = root.childAt(0)

        mounted.handle.update(SampleProps(title = "S", slotName = "slot", confirmOpen = false, count = 1))
        assertEquals(1, clock.pumpFrames())
        mounted.handle.update(SampleProps(title = "S", slotName = "slot", confirmOpen = false, count = 2))
        assertEquals(1, clock.pumpFrames())

        assertSame(initialBtn, root.childAt(0))
        assertTrue(initialBtn.simulateTrackedClick())
        assertEquals(2, observedButtonCount)
        assertTrue(mounted.handle.dispatchBack())
        assertEquals(2, observedBackCount)

        mounted.handle.dispose()
        mounted.handle.dispose()
        root.trackedPeer.disposePeer(root)
        assertFalse(initialBtn.simulateTrackedClick())
        assertEquals(0, backend.activeHandles)
    }

    @Test
    fun navigationSwapCyclesAndExtremePropsMaintainInvariantsAndDisposeZeroLeaks() = runTest {
        val clock = InteropBudgetClock()
        val backend = InteropTrackingBackend()
        val factory = TrackedWidgetFactory(backend)
        val runtime = BirchRuntime(Dispatchers.Unconfined, clock)

        val screen = BirchScreen<SampleProps, SampleEvents>("swap-test") { props, events ->
            BackHandler(enabled = props.confirmOpen) {
                events.onAction()
            }
            Column {
                key(props.slotName) {
                    if (props.confirmOpen) {
                        Column(modifier = Modifier.padding(props.count.dp)) {
                            Text(props.title)
                            Button(onClick = { events.onAction() }) { Text("Confirm") }
                            NativeSlot(props.slotName)
                        }
                    } else {
                        Text("Closed:${props.title}")
                    }
                }
            }
        }

        var actionCalls = 0
        val mounted = runtime.mountScreen(
            screen = screen,
            widgetFactory = factory,
            initialProps = SampleProps(title = "A", slotName = "slotA", confirmOpen = true, count = 0),
            events = object : SampleEvents { override fun onAction() { actionCalls++ } },
        )
        val root = mounted.mount.rootNode
        val outerCol = root.childAt(0)
        val allSeen = mutableListOf<InteropTrackedPeer>()

        fun captureTree(node: BirchNode) {
            (node.peer as? InteropTrackedPeer)?.let { allSeen += it }
            for (c in node.children) captureTree(c)
        }
        captureTree(outerCol)

        val extremes = listOf(
            SampleProps(title = "", slotName = "s1", confirmOpen = false, count = -10),
            SampleProps(title = "X".repeat(15_000), slotName = "s2", confirmOpen = true, count = Int.MAX_VALUE),
            SampleProps(title = "Y", slotName = "s3", confirmOpen = false, count = 0),
            SampleProps(title = "Z", slotName = "s4", confirmOpen = true, count = 1),
            SampleProps(title = "Final", slotName = "s5", confirmOpen = true, count = 2),
        )
        for (p in extremes) {
            mounted.handle.update(p)
            assertEquals(1, clock.pumpFrames())
            assertEquals(1, outerCol.childCount)
            captureTree(outerCol)
        }

        assertTrue(mounted.handle.dispatchBack())
        assertEquals(1, actionCalls)

        val liveNow = mutableSetOf<InteropTrackedPeer>()
        fun collectLive(node: BirchNode) {
            (node.peer as? InteropTrackedPeer)?.let { liveNow += it }
            for (c in node.children) collectLive(c)
        }
        collectLive(root)
        for (n in allSeen) {
            if (n !in liveNow) {
                assertTrue(n.isDisposed)
                assertEquals(1, n.disposeCount)
                assertFalse(n.listenersConnected)
            }
        }

        mounted.handle.dispose()
        mounted.handle.dispose()
        root.trackedPeer.disposePeer(root)
        root.trackedPeer.disposePeer(root)
        assertEquals(0, backend.activeHandles)
    }
}
