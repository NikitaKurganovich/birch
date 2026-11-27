@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.gtk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchNode
import birch.core.BirchTextNode
import birch.core.lazy.LazyColumn
import birch.core.lazy.LazyListState
import birch.core.lazy.items
import birch.core.style.DeviceTheme
import birch.core.ui.Arrangement
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.interop.BirchScreen
import birch.gtk.cinterop.GtkWidget
import birch.gtk.cinterop.birch_gtk_button_emit_clicked
import birch.gtk.cinterop.birch_gtk_display_get_default
import birch.gtk.cinterop.birch_gtk_object_ref
import birch.gtk.cinterop.birch_gtk_object_ref_count
import birch.gtk.cinterop.birch_gtk_object_unref
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.StableRef
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GtkComplianceAndLeakTest {

    private fun clobberStack(): Long {
        val buf = LongArray(256) { it.toLong() }
        return buf.sum()
    }

    private fun awaitCollected(refs: List<WeakReference<*>>, label: String) {
        repeat(8) {
            drainGtkLoop()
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

    @Test
    fun trackedStableRefsBalanceAcrossCreateAndDisposeWithoutDisplay() {
        GtkNativeTracker.resetForTest()
        val ref1: StableRef<String> = GtkNativeTracker.createStableRef("gtk-1")
        val ref2: StableRef<String> = GtkNativeTracker.createStableRef("gtk-2")
        assertEquals(2, GtkNativeTracker.activeStableRefs)
        assertEquals(2, GtkNativeTracker.activeCount)

        GtkNativeTracker.disposeStableRef(ref1)
        assertEquals(1, GtkNativeTracker.activeStableRefs)
        GtkNativeTracker.disposeStableRefPointer(ref2.asCPointer())
        assertEquals(0, GtkNativeTracker.activeStableRefs)
        assertEquals(0, GtkNativeTracker.activeCount)
    }

    @Test
    fun dynamicTreeMutationsReorderConditionalCyclesAndDoubleDisposeAreSafe() {
        if (!requireGtkDisplay()) return
        GtkNativeTracker.resetForTest()
        val display = birch_gtk_display_get_default()
        val clock = GtkTestFrameClock()

        var session: GtkHostSession? = null
        try {
            var items by mutableStateOf(listOf("A", "B", "C", "D"))
            var toggle by mutableStateOf(true)

            session = startWindowSession(
                hostWidget = null,
                display = display,
                defaultStyles = false,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                Column(arrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in items) {
                        key(item) {
                            Text(item)
                        }
                    }
                    if (toggle) {
                        Row { Text("Branch-True") }
                    } else {
                        Column {
                            Button(onClick = {}) { Text("Branch-False") }
                        }
                    }
                }
            }

            clock.pump()
            val col = session.factory.rootNode.childAt(0) as GtkColumnNode
            val nodeA = col.childAt(0) as GtkTextNode
            val nodeB = col.childAt(1) as GtkTextNode
            val nodeC = col.childAt(2) as GtkTextNode
            val nodeD = col.childAt(3) as GtkTextNode

            // Reorder [A, B, C, D] -> [D, B, A, C]
            items = listOf("D", "B", "A", "C")
            clock.pump()
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(2))
            assertSame(nodeC, col.childAt(3))

            // Insert at middle: [D, B, X, A, C]
            items = listOf("D", "B", "X", "A", "C")
            clock.pump()
            val nodeX = col.childAt(2) as GtkTextNode
            assertEquals("X", nodeX.text)
            assertSame(nodeA, col.childAt(3))
            assertSame(nodeC, col.childAt(4))

            // Boundary removals: start, middle, end
            items = listOf("B", "X", "A", "C")
            clock.pump()
            assertTrue(nodeD.isDisposed)

            items = listOf("B", "A", "C")
            clock.pump()
            assertTrue(nodeX.isDisposed)

            items = listOf("B", "A")
            clock.pump()
            assertTrue(nodeC.isDisposed)
            assertFalse(nodeA.isDisposed)
            assertFalse(nodeB.isDisposed)
            assertEquals(listOf("B", "A"), col.children.take(2).map { (it as BirchTextNode).text })

            // 6 conditional toggle cycles
            repeat(6) { cycle ->
                toggle = !toggle
                clock.pump()
                assertEquals(3, col.childCount, "cycle=$cycle")
            }

            // Double dispose on root must remain idempotent
            session.birchRoot.dispose()
            session.birchRoot.dispose()
            session = null
            drainGtkLoop()
            assertEquals(0, GtkNativeTracker.activeHandles)
            assertEquals(0, GtkNativeTracker.activeStableRefs)
            assertEquals(0, GtkNativeTracker.activeCount)
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
        assertEquals(0, GtkNativeTracker.activeCount)
    }

    @Test
    fun buttonClosureUpdatesAcrossRecompositionAndDisconnectsAfterUnmount() {
        if (!requireGtkDisplay()) return
        GtkNativeTracker.resetForTest()
        val display = birch_gtk_display_get_default()
        val clock = GtkTestFrameClock()

        var session: GtkHostSession? = null
        var heldButtonRef: CPointer<GtkWidget>? = null
        try {
            var showButton by mutableStateOf(true)
            var count by mutableStateOf(0)
            var observed = -1

            session = startWindowSession(
                hostWidget = null,
                display = display,
                defaultStyles = false,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Dark,
                externalClock = clock,
            ) {
                Column {
                    if (showButton) {
                        Button(onClick = { observed = count }) {
                            Text("Count $count")
                        }
                    }
                }
            }
            clock.pump()

            val col = session.factory.rootNode.childAt(0) as GtkColumnNode
            val btn = col.childAt(0) as GtkButtonNode
            birch_gtk_object_ref(btn.widget)
            heldButtonRef = btn.widget

            count = 1
            clock.pump()
            count = 2
            clock.pump()

            assertSame(btn, col.childAt(0))
            birch_gtk_button_emit_clicked(btn.widget)
            assertEquals(2, observed)

            // Unmount button, drain GLib, verify disconnected native signal does not mutate observed.
            showButton = false
            clock.pump()
            assertTrue(btn.isDisposed)
            assertEquals(1u, birch_gtk_object_ref_count(heldButtonRef))

            birch_gtk_button_emit_clicked(heldButtonRef)
            assertEquals(2, observed)

            session.birchRoot.dispose()
            session = null
            birch_gtk_object_unref(heldButtonRef)
            heldButtonRef = null
            drainGtkLoop()
            assertEquals(0, GtkNativeTracker.activeCount)
        } finally {
            session?.birchRoot?.dispose()
            heldButtonRef?.let { birch_gtk_object_unref(it) }
            drainGtkLoop()
        }
        assertEquals(0, GtkNativeTracker.activeCount)
    }

    @Test
    fun birchGtkMountWidgetUpdatesPropsDispatchesBackAndDisposesCleanly() {
        if (!requireGtkDisplay()) return
        GtkNativeTracker.resetForTest()
        val display = birch_gtk_display_get_default()

        data class Props(val title: String, val step: Int, val backEnabled: Boolean)
        val events = mutableListOf<Int>()

        val screen = BirchScreen<Props, (Int) -> Unit>("gtk-mount-test") { props, onAction ->
            BackHandler(enabled = props.backEnabled) { onAction(-100) }
            Column {
                Button(onClick = { onAction(props.step) }) {
                    Text(props.title)
                }
            }
        }

        var host: BirchGtkHost<Props>? = null
        try {
            host = BirchGtk.mountWidget(
                screen = screen,
                initialProps = Props("Initial", 7, backEnabled = true),
                events = { events += it },
                display = display,
                defaultStyles = false,
            )
            drainGtkLoop()
            assertTrue(host.dispatchBack())
            assertEquals(-100, events.last())

            host.update(Props("Updated", 77, backEnabled = false))
            drainGtkLoop()

            host.dispose()
            host.dispose()
            host = null
            drainGtkLoop()
            assertEquals(0, BirchGtkRuntime.runtime.activeMountCount)
            assertEquals(0, GtkNativeTracker.activeCount)
        } finally {
            host?.dispose()
            drainGtkLoop()
        }
        assertEquals(0, GtkNativeTracker.activeCount)
    }

    @Test
    fun extremePropsAnd10kStringsExecuteSafelyAndZeroLeaksOnDispose() {
        if (!requireGtkDisplay()) return
        GtkNativeTracker.resetForTest()
        val display = birch_gtk_display_get_default()
        val clock = GtkTestFrameClock()

        var session: GtkHostSession? = null
        try {
            val hugeText = "G".repeat(12_000)
            var extremeToggle by mutableStateOf(true)
            session = startWindowSession(
                hostWidget = null,
                display = display,
                defaultStyles = false,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                val padDp = if (extremeToggle) (-12).dp else Dp(Float.NaN)
                val wDp = if (extremeToggle) 0.dp else Dp(Float.POSITIVE_INFINITY)
                Column(
                    modifier = Modifier.padding(padDp).grow(1f),
                    arrangement = Arrangement.spacedBy(if (extremeToggle) (-8).dp else Dp(100_000f)),
                ) {
                    Text(
                        text = if (extremeToggle) hugeText else "",
                        modifier = Modifier.size(wDp, 1.dp),
                    )
                    Spacer(Modifier.size(Int.MAX_VALUE.toFloat().dp, 0.dp))
                    LazyColumn(
                        state = LazyListState(),
                        modifier = Modifier.size(300.dp, 200.dp),
                    ) {
                        items(50, key = { it }) { idx ->
                            Text("Row $idx")
                        }
                    }
                }
            }
            clock.pump()
            extremeToggle = false
            clock.pump()
            assertNotEquals(0, session.factory.rootNode.childCount)

            session.birchRoot.dispose()
            session = null
            drainGtkLoop()
            assertEquals(0, GtkNativeTracker.activeCount)
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
        assertEquals(0, GtkNativeTracker.activeCount)
    }

    private fun mountUnmountedConditionalSubtreeWeakRefs(
        clock: GtkTestFrameClock,
        sessionRef: (GtkHostSession) -> Unit,
    ): List<WeakReference<BirchNode>> {
        val display = birch_gtk_display_get_default()
        var show by mutableStateOf(true)
        var counter by mutableStateOf(0)
        val session = startWindowSession(
            hostWidget = null,
            display = display,
            defaultStyles = false,
            userCss = null,
            userCssPath = null,
            fixedDeviceTheme = DeviceTheme.Light,
            externalClock = clock,
        ) {
            Column {
                if (show) {
                    Row {
                        Button(onClick = { counter++ }) {
                            Text("Weak Gtk $counter")
                        }
                        Spacer(Modifier.size(8.dp, 8.dp))
                    }
                }
            }
        }
        sessionRef(session)
        clock.pump()

        val outerCol = session.factory.rootNode.childAt(0)
        val row = outerCol.childAt(0)
        val btn = row.childAt(0)
        val txt = btn.childAt(0)
        val spacer = row.childAt(1)

        val refs = listOf(
            WeakReference(row),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference(spacer),
        )

        show = false
        clock.pump()
        assertTrue((row as GtkWidgetNode).isDisposed)
        assertTrue((btn as GtkWidgetNode).isDisposed)
        assertTrue((txt as GtkWidgetNode).isDisposed)
        assertTrue((spacer as GtkWidgetNode).isDisposed)
        return refs
    }

    private fun mountFullSessionAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val display = birch_gtk_display_get_default()
        val clock = GtkTestFrameClock()
        val session = startWindowSession(
            hostWidget = null,
            display = display,
            defaultStyles = false,
            userCss = null,
            userCssPath = null,
            fixedDeviceTheme = DeviceTheme.Dark,
            externalClock = clock,
        ) {
            Column {
                Button(onClick = {}) {
                    Text("Disposable Root Tree")
                }
                LazyColumn(modifier = Modifier.size(200.dp, 120.dp)) {
                    items(10, key = { it }) { idx -> Text("Lazy $idx") }
                }
            }
        }
        clock.pump()

        val rootNode = session.factory.rootNode
        val col = rootNode.childAt(0)
        val btn = col.childAt(0)
        val txt = btn.childAt(0)
        val lazy = col.childAt(1)

        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(rootNode),
            WeakReference(col),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference(lazy),
        )

        session.birchRoot.dispose()
        drainGtkLoop()
        return refs
    }

    @Test
    fun unmountedGtkNodesAndDisposedSessionsAreGarbageCollectedWithZeroLeaks() {
        if (!requireGtkDisplay()) return
        GtkNativeTracker.resetForTest()

        var activeSession: GtkHostSession? = null
        val clock = GtkTestFrameClock()
        try {
            val conditionalRefs = mountUnmountedConditionalSubtreeWeakRefs(clock) { activeSession = it }
            clobberStack()
            awaitCollected(conditionalRefs, "GTK conditional subtree unmount")
            activeSession?.birchRoot?.dispose()
            activeSession = null
            drainGtkLoop()
            assertEquals(0, GtkNativeTracker.activeCount)

            val fullRefs = mountFullSessionAndDisposeWeakRefs()
            clobberStack()
            awaitCollected(fullRefs, "GTK full session dispose")
            assertEquals(0, GtkNativeTracker.activeHandles)
            assertEquals(0, GtkNativeTracker.activeStableRefs)
            assertEquals(0, GtkNativeTracker.activeCount)
        } finally {
            activeSession?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }
}
