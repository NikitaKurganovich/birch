@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.gtk

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchNode
import birch.core.image.ImageNetworkEngine
import birch.core.image.ImageSource
import birch.core.image.LocalBirchImageNetworkEngine
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.style.DeviceTheme
import birch.core.style.StyleSpec
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.scale
import birch.core.ui.size
import birch.core.widgets.BasicDialog
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Layout
import birch.core.widgets.OverlayDismissReason
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.core.widgets.rememberOverlayState
import birch.gtk.cinterop.birch_gtk_button_emit_clicked
import birch.gtk.cinterop.birch_gtk_display_get_default
import birch.gtk.cinterop.birch_gtk_label_get_text
import birch.gtk.cinterop.birch_gtk_widget_allocate_child
import birch.gtk.cinterop.birch_gtk_widget_get_height
import birch.gtk.cinterop.birch_gtk_widget_get_parent
import birch.gtk.cinterop.birch_gtk_widget_get_width
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import platform.posix.usleep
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

    private fun awaitCollectedSinglePass(refs: List<WeakReference<*>>, label: String) {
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

    private fun mountDialogAndCaptureWeakRefs(): Pair<List<WeakReference<BirchNode>>, List<OverlayDismissReason>> {
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(styleSheets = styleSheets, onTreeDirty = {})
        val trackingFactory = TrackingGtkWidgetFactory(GtkWidgetFactory(hostContext))
        val harness = GtkContractHarness(styleSheets, hostContext, trackingFactory)
        val reasons = mutableListOf<OverlayDismissReason>()
        try {
            harness.setContent {
                val overlayState = rememberOverlayState(initiallyVisible = true)
                Column {
                    Button(onClick = {}) { Text("Background") }
                    BasicDialog(
                        state = overlayState,
                        onDismissRequest = { reasons += it },
                    ) {
                        Text("Modal Content")
                    }
                }
            }
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            val root = harness.root as GtkRootNode
            birch_gtk_widget_allocate_child(root.widget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()

            val col = root.childAt(0)
            val dialog = col.childAt(1) as GtkDialogNode
            val dialogText = dialog.childAt(0)
            assertTrue(dialog.isActiveOverlay)
            assertTrue(birch_gtk_widget_get_width(dialog.widget) > 0)
            assertTrue(birch_gtk_widget_get_height(dialog.widget) > 0)
            assertEquals(400, birch_gtk_widget_get_width(dialog.scrimWidget))
            assertEquals(300, birch_gtk_widget_get_height(dialog.scrimWidget))
            assertEquals(root.widget, birch_gtk_widget_get_parent(dialog.scrimWidget))
            assertEquals(root.widget, birch_gtk_widget_get_parent(dialog.widget))

            dialog.handleScrimClick()
            assertEquals(OverlayDismissReason.OutsideClick, reasons.last())
            assertTrue(root.dispatchEscapeKey())
            assertEquals(OverlayDismissReason.EscapeOrBack, reasons.last())

            val refs = listOf(
                WeakReference<BirchNode>(root),
                WeakReference(col),
                WeakReference<BirchNode>(dialog),
                WeakReference(dialogText),
            )
            harness.dispose()
            harness.afterDisposeVerify()
            return refs to reasons
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun gtkDialogAllocatesOverlayAndScrimHandlesClickAndEscapeAndDisposesCleanly() {
        if (!requireGtkDisplay()) return
        val (refs, reasons) = mountDialogAndCaptureWeakRefs()
        assertEquals(listOf(OverlayDismissReason.OutsideClick, OverlayDismissReason.EscapeOrBack), reasons)
        awaitCollectedSinglePass(refs, "GTK overlay dialog dispose")
    }

    @Test
    fun gtkImageNodeDoesNotRefetchOnScaleOrOpacityUpdatesAndCancelsOnDeactivate() {
        if (!requireGtkDisplay()) return
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(styleSheets = styleSheets, onTreeDirty = {})
        val trackingFactory = TrackingGtkWidgetFactory(GtkWidgetFactory(hostContext))
        val harness = GtkContractHarness(styleSheets, hostContext, trackingFactory)
        var fetchCount = 0
        val engine = ImageNetworkEngine { _, _ ->
            fetchCount++
            byteArrayOf(1, 2, 3, 4)
        }
        var scaleVal by mutableStateOf(1f)
        var opacityVal by mutableStateOf(1f)

            var harnessDisposed = false
            try {
                harness.setContent {
                    CompositionLocalProvider(LocalBirchImageNetworkEngine provides engine) {
                        birch.core.widgets.Image(
                            source = ImageSource.Remote("https://example.invalid/gtk-dedupe.png"),
                            modifier = Modifier.scale(scaleVal),
                            style = StyleSpec(opacity = opacityVal),
                        )
                    }
                }
                repeat(200) {
                    harness.pump()
                    drainGtkLoop()
                    if (fetchCount > 0) return@repeat
                    usleep(1000u)
                }
                assertEquals(1, fetchCount)

                scaleVal = 1.4f
                opacityVal = 0.5f
                repeat(10) {
                    harness.pump()
                    drainGtkLoop()
                    usleep(500u)
                }
                assertEquals(1, fetchCount)

                var started = 0
                var cancellations = 0
                val directImage = trackingFactory.image() as GtkImageNode
                try {
                    directImage.networkEngine = ImageNetworkEngine { _, _ ->
                        started++
                        try {
                            awaitCancellation()
                        } catch (ce: CancellationException) {
                            cancellations++
                            throw ce
                        }
                    }
                    directImage.source = ImageSource.Remote("https://example.invalid/gtk-slow.png")
                    directImage.onInserted()
                    repeat(200) {
                        drainGtkLoop()
                        if (started > 0) return@repeat
                        usleep(1000u)
                    }
                    assertEquals(1, started)

                    directImage.onDeactivate()
                    repeat(200) {
                        drainGtkLoop()
                        if (cancellations > 0) return@repeat
                        usleep(1000u)
                    }
                    assertEquals(1, cancellations)

                    directImage.onReuse()
                    repeat(200) {
                        drainGtkLoop()
                        if (started > 1) return@repeat
                        usleep(1000u)
                    }
                    assertEquals(2, started)
                } finally {
                    directImage.onRelease()
                }

                harnessDisposed = true
                harness.dispose()
                harness.afterDisposeVerify()
            } finally {
                if (!harnessDisposed) {
                    harness.dispose()
                    harness.afterDisposeVerify()
                }
            }
    }

    private fun mountGtkLazyDeactivateReuseReleaseWeakRefs(): List<WeakReference<BirchNode>> {
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(styleSheets = styleSheets, onTreeDirty = {})
        val trackingFactory = TrackingGtkWidgetFactory(GtkWidgetFactory(hostContext))
        val harness = GtkContractHarness(styleSheets, hostContext, trackingFactory)
        var itemsList by mutableStateOf(listOf(0, 1))
        val refs = mutableListOf<WeakReference<BirchNode>>()
        try {
            harness.setContent {
                LazyColumn(modifier = Modifier.size(200.dp, 120.dp)) {
                    items(itemsList.size, key = { "gtk-item-${itemsList[it]}" }) { idx ->
                        Column {
                            Layout { Text("L$idx") }
                            BasicDialog(visible = false, onDismissRequest = {}) {
                                Text("Hidden D$idx")
                            }
                        }
                    }
                }
            }
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            val lazy = harness.root.childAt(0)
            refs += WeakReference<BirchNode>(harness.root)
            refs += WeakReference(lazy)

            itemsList = emptyList()
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            itemsList = listOf(0, 1)
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            harness.dispose()
            harness.afterDisposeVerify()
            return refs
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun gtkLazyColumnDeactivateReuseAndReleaseDisposesAllPeersWithZeroLeaks() {
        if (!requireGtkDisplay()) return
        val refs = mountGtkLazyDeactivateReuseReleaseWeakRefs()
        awaitCollectedSinglePass(refs, "GTK lazy deactivate reuse release")
    }
}
