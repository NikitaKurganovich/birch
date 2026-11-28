@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.gtk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchNode
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.style.DeviceTheme
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.gtk.cinterop.birch_gtk_button_emit_clicked
import birch.gtk.cinterop.birch_gtk_display_get_default
import birch.gtk.cinterop.birch_gtk_label_get_text
import birch.gtk.cinterop.birch_gtk_widget_get_parent
import birch.interop.BirchScreen
import birch.test.RendererContractHarness
import birch.test.RendererContractTest
import birch.test.StandaloneRendererHarness
import kotlinx.cinterop.toKString
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class GtkContractHarness(
    private val styleSheets: GtkStyleSheetManager,
    private val hostContext: GtkHostContext,
    private val trackingFactory: TrackingGtkWidgetFactory,
) : StandaloneRendererHarness(
    factory = trackingFactory,
    onClickButton = { btn ->
        birch_gtk_button_emit_clicked((btn as GtkWidgetNode).widget)
    },
    dispatcher = GlibMainDispatcher(),
    beforePump = { drainGtkLoop() },
    afterPulse = { drainGtkLoop() },
    nodeDisposedState = { (it as? GtkWidgetNode)?.isDisposed },
    extraDisposeNode = { (it as? GtkWidgetNode)?.disposePeer() },
    nativeChildTextsVerifier = { container, expectedTexts ->
        expectedTexts.forEachIndexed { idx, expected ->
            val child = container.childAt(idx)
            if (child is GtkTextNode) {
                assertEquals(expected, birch_gtk_label_get_text(child.widget)?.toKString())
            }
        }
    },
    detachedVerifier = { node ->
        val gtkNode = node as GtkWidgetNode
        assertTrue(gtkNode.isDisposed)
        assertNull(birch_gtk_widget_get_parent(gtkNode.widget))
    },
    extremeLayoutHook = {
        hostContext.flushPendingUpdates()
        drainGtkLoop()
    },
    onDisposeRoot = { root ->
        (root as GtkRootNode).disposePeer()
        styleSheets.dispose()
        drainGtkLoop()
    },
) {
    private var verified = false

    override fun afterDisposeVerify() {
        if (verified) return
        verified = true
        drainGtkLoop()
        trackingFactory.verifyAllDisposedAndReleaseGuards()
    }

    override fun dispose() {
        super.dispose()
        // Note: guard refs stay alive until afterDisposeVerify() (which verifies refcount == 1
        // before unreffing), or until GC cleanup if a test aborts early.
    }
}

class GtkComplianceAndLeakTest : RendererContractTest() {

    override fun createHarness(): RendererContractHarness? {
        if (!requireGtkDisplay()) return null
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(
            styleSheets = styleSheets,
            onTreeDirty = {},
        )
        val trackingFactory = TrackingGtkWidgetFactory(GtkWidgetFactory(hostContext))
        return GtkContractHarness(styleSheets, hostContext, trackingFactory)
    }

    private fun clobberStack(): Long {
        val buf = LongArray(256) { it.toLong() }
        return buf.sum()
    }

    private fun awaitCollectedSinglePass(refs: List<WeakReference<*>>, label: String) {
        // Drain GLib idle/destroy notifications so GDestroyNotify disposes native StableRefs first.
        drainGtkLoop()
        clobberStack()
        GC.collect()
        val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
        assertEquals(
            0,
            aliveIndices.size,
            "$label: expected all WeakReferences to be collected in single GC pass, alive indices=$aliveIndices",
        )
    }

    @Test
    fun birchGtkMountWidgetUpdatesPropsDispatchesBackAndDisposesCleanly() {
        if (!requireGtkDisplay()) return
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
            assertEquals(0, sharedEmbeddedBaseRefCount(display))
        } finally {
            host?.dispose()
            drainGtkLoop()
        }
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

        var activeSession: GtkHostSession? = null
        val clock = GtkTestFrameClock()
        try {
            val conditionalRefs = mountUnmountedConditionalSubtreeWeakRefs(clock) { activeSession = it }
            awaitCollectedSinglePass(conditionalRefs, "GTK conditional subtree unmount")
            activeSession?.birchRoot?.dispose()
            activeSession = null
            drainGtkLoop()

            val fullRefs = mountFullSessionAndDisposeWeakRefs()
            awaitCollectedSinglePass(fullRefs, "GTK full session dispose")
        } finally {
            activeSession?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }
}
