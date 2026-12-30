@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposition
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchComposition
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.LocalBirchImageNetworkEngine
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.OverlayState
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.rememberOverlayState
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_emit_clicked
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_get_texture_size
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_get_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_allocate_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_height
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_width
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.getenv
import platform.posix.getpid
import platform.posix.remove
import platform.posix.usleep
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.test.RendererContractHarness
import dev.babananick.birch.test.RendererContractTest
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.cinterop.toKString
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class GtkContractHarness(
    private val styleSheets: GtkStyleSheetManager,
    private val hostContext: GtkHostContext,
    private val trackingFactory: TrackingGtkWidgetFactory,
) : StandaloneRendererHarness(
    factory = trackingFactory,
    onClickButton = { btn ->
        birch_gtk_button_emit_clicked(btn.gtkWidget)
    },
    dispatcher = GlibMainDispatcher(),
    beforePump = { drainGtkLoop() },
    afterPulse = { drainGtkLoop() },
    nodeDisposedState = { it.gtkPeerOrNull?.isDisposed },
    extraDisposeNode = { it.disposeGtkPeer() },
    nativeChildTextsVerifier = { container, expectedTexts ->
        expectedTexts.forEachIndexed { idx, expected ->
            val child = container.childAt(idx)
            if (child.kind == BirchNodeKind.Text) {
                assertEquals(expected, birch_gtk_label_get_text(child.gtkWidget)?.toKString())
            }
        }
    },
    detachedVerifier = { node ->
        val gtkPeer = node.gtkPeer
        assertTrue(gtkPeer.isDisposed)
        assertNull(birch_gtk_widget_get_parent(gtkPeer.widget))
    },
    extremeLayoutHook = {
        hostContext.flushPendingUpdates()
        drainGtkLoop()
    },
    onDisposeRoot = { root ->
        root.disposeGtkPeer()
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
        assertTrue(row.isGtkDisposed)
        assertTrue(btn.isGtkDisposed)
        assertTrue(txt.isGtkDisposed)
        assertTrue(spacer.isGtkDisposed)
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

            val root = harness.root
            val rootPeer = root.peer as GtkContainerPeer
            birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()

            val col = root.childAt(0)
            val dialog = col.childAt(1)
            val dialogPeer = dialog.peer as GtkOverlayPeer
            val dialogText = dialog.childAt(0)
            assertTrue(dialogPeer.isActiveOverlay)
            assertTrue(birch_gtk_widget_get_width(dialogPeer.widget) > 0)
            assertTrue(birch_gtk_widget_get_height(dialogPeer.widget) > 0)
            assertEquals(400, birch_gtk_widget_get_width(dialogPeer.scrimWidget))
            assertEquals(300, birch_gtk_widget_get_height(dialogPeer.scrimWidget))
            assertEquals(root.gtkWidget, birch_gtk_widget_get_parent(dialogPeer.scrimWidget))
            assertEquals(root.gtkWidget, birch_gtk_widget_get_parent(dialogPeer.widget))

            dialogPeer.handleScrimClick()
            assertEquals(OverlayDismissReason.OutsideClick, reasons.last())
            assertTrue(rootPeer.dispatchEscapeKey())
            assertEquals(OverlayDismissReason.EscapeOrBack, reasons.last())

            val refs = listOf(
                WeakReference<BirchNode>(root),
                WeakReference(col),
                WeakReference(dialog),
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
                        dev.babananick.birch.core.widgets.Image(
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
                val directImage = trackingFactory.createNode(BirchNodeKind.Image)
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

    @Test
    fun gtkLeavingTabWithDevOverlayKeepsRootAliveAndRendersNextTab() {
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
        var tab by mutableStateOf(0)
        var showDev by mutableStateOf(true)
        try {
            harness.setContent {
                CompositionLocalProvider(LocalBirchRoot provides harness.root) {
                    if (tab == 0) {
                        Column {
                            DevOverlay(visible = showDev)
                            Text("Tab A")
                        }
                    } else {
                        Text("Tab B")
                    }
                }
            }
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            val gtkRoot = harness.root
            assertTrue(!gtkRoot.isGtkDisposed, "Root must stay alive on initial mount")

            showDev = false
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()
            assertTrue(!gtkRoot.isGtkDisposed, "Hiding DevOverlay must not dispose root")

            showDev = true
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            tab = 1
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            assertTrue(!gtkRoot.isGtkDisposed, "Switching away from DevOverlay tab must not dispose root")
            assertEquals(1, harness.root.childCount)
            val labelNode = harness.root.childAt(0)
            assertEquals("Tab B", birch_gtk_label_get_text(labelNode.gtkWidget)?.toKString())
            assertEquals(gtkRoot.gtkWidget, birch_gtk_widget_get_parent(labelNode.gtkWidget))

            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun gtkImageNodeDecodesLocalAndUriWebpWithoutExternalEngine() {
        if (!requireGtkDisplay()) return
        val webpBytes = byteArrayOf(
            82, 73, 70, 70, 28, 0, 0, 0, 87, 69, 66, 80, 86, 80, 56, 76, 15, 0, 0, 0,
            47, 3, 64, 0, 0, 7, 16, -3, -113, -2, 7, 34, -94, -1, 1, 0,
        )
        val tmpDir = (
            getenv("TMPDIR")?.toKString()?.takeIf { it.isNotBlank() }
                ?: getenv("TEMP")?.toKString()?.takeIf { it.isNotBlank() }
                ?: getenv("TMP")?.toKString()?.takeIf { it.isNotBlank() }
                ?: "/tmp"
            ).replace('\\', '/').trimEnd('/')
        val tmpPath = "$tmpDir/birch_gtk_test_${getpid()}.webp"
        val encodedTmpPath = tmpPath.replace(" ", "%20")
        val tmpUri = if (encodedTmpPath.startsWith("/")) {
            "file://$encodedTmpPath"
        } else {
            "file:///$encodedTmpPath"
        }
        val file = fopen(tmpPath, "wb")
        assertTrue(file != null, "Failed to create temp webp file at $tmpPath")
        try {
            webpBytes.usePinned { pinned ->
                val written = fwrite(pinned.addressOf(0), 1u, webpBytes.size.toULong(), file)
                assertEquals(webpBytes.size.toULong(), written)
            }
        } finally {
            fclose(file)
        }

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
        try {
            harness.setContent {
                Column {
                    dev.babananick.birch.core.widgets.Image(source = ImageSource.LocalFile(tmpPath))
                    dev.babananick.birch.core.widgets.Image(source = ImageSource.Remote(tmpUri))
                }
            }
            val col = harness.root.childAt(0)
            val localImg = col.childAt(0)
            val remoteImg = col.childAt(1)

            repeat(500) {
                harness.pump()
                hostContext.flushPendingUpdates()
                drainGtkLoop()
                val loaded = memScoped {
                    val w = alloc<IntVar>()
                    val h = alloc<IntVar>()
                    birch_gtk_image_get_texture_size(remoteImg.gtkWidget, w.ptr, h.ptr) == 1 &&
                        w.value == 4 && h.value == 2
                }
                if (loaded) return@repeat
                usleep(2000u)
            }

            memScoped {
                val w = alloc<IntVar>()
                val h = alloc<IntVar>()
                assertEquals(1, birch_gtk_image_get_texture_size(localImg.gtkWidget, w.ptr, h.ptr), "LocalFile webp did not decode")
                assertEquals(4, w.value)
                assertEquals(2, h.value)
                assertEquals(1, birch_gtk_image_get_texture_size(remoteImg.gtkWidget, w.ptr, h.ptr), "Remote URI webp did not decode")
                assertEquals(4, w.value)
                assertEquals(2, h.value)
            }

            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
            remove(tmpPath)
        }
    }

    private fun mountPooledCssNodesAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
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

        var mounted by mutableStateOf(true)
        var count by mutableStateOf(0)
        val sharedStyle = style {
            background(dev.babananick.birch.core.ui.Color(0xFF123456u))
            cornerRadius = 6.dp
        }
        val weakRefs: List<WeakReference<BirchNode>>
        try {
            harness.setContent {
                if (mounted) {
                    Column {
                        repeat(8) { idx ->
                            Text("Row $idx ($count)", style = sharedStyle)
                        }
                    }
                }
            }
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            val col = harness.root.childAt(0)
            assertEquals(8, col.childCount)
            val nodes = (0 until col.childCount).map { col.childAt(it) }
            weakRefs = nodes.map { WeakReference<BirchNode>(it) }
            val classes = nodes.map { styleSheets.pooledClassName(it.gtkPeer.nodeId) }.toSet()
            assertEquals(1, classes.size, "Identical styled widgets must share a single pooled CSS class: $classes")
            assertTrue(classes.single() != null)
            assertEquals(1, styleSheets.pooledRuleCount)

            // Changing text only must not allocate a new CSS rule or flush the stylesheet.
            count = 1
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()
            assertEquals(1, styleSheets.pooledRuleCount)
            assertEquals("Row 0 (1)", birch_gtk_label_get_text(nodes[0].gtkWidget)?.toKString())

            // Unmount subtree and verify deterministic disposal.
            mounted = false
            harness.pump()
            hostContext.flushPendingUpdates()
            drainGtkLoop()
            assertEquals(0, harness.root.childCount)
            assertTrue(nodes.all { it.isGtkDisposed })

            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
        return weakRefs
    }

    @Test
    fun pooledCssRulesReuseClassesAcrossIdenticalNodesAndCollectCleanlyAfterUnmount() {
        if (!requireGtkDisplay()) return
        val weakRefs = mountPooledCssNodesAndDisposeWeakRefs()
        awaitCollectedSinglePass(weakRefs, "pooled CSS GtkTextNodes")
    }

    private fun exerciseOverlayAnimationCacheAndCycles(): Pair<List<WeakReference<BirchNode>>, List<String>> {
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(styleSheets = styleSheets, onTreeDirty = {})
        val gtkFactory = GtkWidgetFactory(hostContext)
        val trackingFactory = TrackingGtkWidgetFactory(gtkFactory)
        val clock = GtkTestFrameClock()

        val overlayState = OverlayState(initiallyVisible = false)
        var showOverlay by mutableStateOf(true)
        var dialogLabel by mutableStateOf("Initial")
        var dismissTag by mutableStateOf(0)
        val dismissLog = mutableListOf<String>()
        val weakRefs = mutableListOf<WeakReference<BirchNode>>()

        var composition: dev.babananick.birch.core.BirchRoot? = null
        try {
            composition = BirchComposition(
                widgetFactory = trackingFactory,
                mainDispatcher = GlibMainDispatcher(),
                frameClock = clock,
                onDispose = { gtkFactory.rootNode.disposeGtkPeer() },
            ) {
                Column {
                    Text("Background")
                    if (showOverlay) {
                        BasicDialog(
                            state = overlayState,
                            animation = OverlayAnimation.Fade(enterDurationMillis = 200),
                            onDismissRequest = { reason -> dismissLog += "$reason:$dismissTag" },
                        ) {
                            Column {
                                Text(dialogLabel)
                            }
                        }
                    }
                }
            }
            clock.pump(steps = 2)
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            val root = gtkFactory.rootNode
            val rootPeer = root.peer as GtkContainerPeer
            val col = root.childAt(0)
            weakRefs += WeakReference<BirchNode>(root)
            weakRefs += WeakReference<BirchNode>(col)

            // Hidden overlay keeps the zero-active-overlay fast path active (not mounted yet).
            assertEquals(1, col.childCount)
            assertFalse(hostContext.hasActiveOverlays)
            assertFalse(rootPeer.dispatchEscapeKey())
            birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()
            assertFalse(hostContext.rootLayoutInvalidated)

            // Start animated presentation and step through multiple OVERLAY_ANIM frames.
            overlayState.show(OverlayAnimation.Fade(enterDurationMillis = 200))
            clock.pump(steps = 2)
            hostContext.flushPendingUpdates()
            drainGtkLoop()
            assertEquals(2, col.childCount)
            val dialog = col.childAt(1)
            val dialogPeer = dialog.peer as GtkOverlayPeer
            weakRefs += WeakReference<BirchNode>(dialog)
            assertTrue(hostContext.hasActiveOverlays)
            birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()
            val initialPasses = dialogPeer.layoutPassCount
            assertEquals(1, initialPasses)
            assertFalse(hostContext.rootLayoutInvalidated)

            var sawIntermediateProgress = false
            repeat(8) {
                clock.pump(steps = 1)
                hostContext.flushPendingUpdates()
                drainGtkLoop()
                if (dialog.animationProgress in 0.01f..0.99f) sawIntermediateProgress = true
                birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
                drainGtkLoop()
            }
            assertTrue(sawIntermediateProgress, "Expected multi-frame enter animation progress updates")
            assertEquals(
                initialPasses,
                dialogPeer.layoutPassCount,
                "Pure OVERLAY_ANIM frames must reuse cached overlay layout",
            )
            assertFalse(
                hostContext.rootLayoutInvalidated,
                "Pure OVERLAY_ANIM frames must not invalidate background root layout",
            )

            // Finish enter transition so overlay settles at progress == 1f.
            clock.pump(steps = 10)
            hostContext.flushPendingUpdates()
            drainGtkLoop()

            // Nested grandchild Text mutation inside Dialog must invalidate overlay layout only.
            dialogLabel = "A".repeat(256)
            clock.pump(steps = 2)
            hostContext.flushPendingUpdates()
            drainGtkLoop()
            assertFalse(
                hostContext.rootLayoutInvalidated,
                "Descendant mutation inside overlay must not invalidate background root layout",
            )
            birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()
            assertEquals(initialPasses + 1, dialogPeer.layoutPassCount)
            assertEquals(dialogLabel, birch_gtk_label_get_text(dialog.childAt(0).childAt(0).gtkWidget)?.toKString())

            // Empty string boundary + viewport resize must invalidate and re-layout cleanly.
            dialogLabel = ""
            clock.pump(steps = 2)
            hostContext.flushPendingUpdates()
            birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 640f, 480f, 1f, 1f)
            drainGtkLoop()
            assertEquals(initialPasses + 2, dialogPeer.layoutPassCount)
            assertEquals(640, birch_gtk_widget_get_width(dialogPeer.scrimWidget))
            assertEquals(480, birch_gtk_widget_get_height(dialogPeer.scrimWidget))

            // Stale closure prevention: update captured state without changing tree structure.
            dismissTag = 2
            clock.pump(steps = 2)
            hostContext.flushPendingUpdates()
            dialogPeer.handleScrimClick()
            assertTrue(rootPeer.dispatchEscapeKey())

            // 5 conditional mount/unmount cycles must keep child counts and overlay registry exact.
            repeat(5) { cycle ->
                showOverlay = false
                clock.pump(steps = 2)
                hostContext.flushPendingUpdates()
                birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 640f, 480f, 1f, 1f)
                drainGtkLoop()
                assertEquals(1, col.childCount, "Cycle $cycle unmount drifted child count")
                assertFalse(hostContext.hasActiveOverlays)

                showOverlay = true
                clock.pump(steps = 2)
                hostContext.flushPendingUpdates()
                birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 640f, 480f, 1f, 1f)
                drainGtkLoop()
                assertEquals(2, col.childCount, "Cycle $cycle remount drifted child count")
                assertTrue(hostContext.hasActiveOverlays)
                weakRefs += WeakReference<BirchNode>(col.childAt(1))
            }

            composition.dispose()
            composition = null
            styleSheets.dispose()
            drainGtkLoop()
            trackingFactory.verifyAllDisposedAndReleaseGuards()
            return weakRefs to dismissLog
        } finally {
            composition?.dispose()
            styleSheets.dispose()
            trackingFactory.releaseGuardsBestEffort()
            drainGtkLoop()
        }
    }

    @Test
    fun overlayAnimationReusesCachedLayoutRecomputesOnContentOrViewportChangeAndCyclesCleanly() {
        if (!requireGtkDisplay()) return
        val (refs, dismissLog) = exerciseOverlayAnimationCacheAndCycles()
        assertEquals(
            listOf(
                "${OverlayDismissReason.OutsideClick}:2",
                "${OverlayDismissReason.EscapeOrBack}:2",
            ),
            dismissLog,
        )
        awaitCollectedSinglePass(refs, "GTK animated overlay cache & cycles")
    }

    private fun exerciseScopedScrollPaneDirtying(): List<WeakReference<BirchNode>> {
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

        var headerText by mutableStateOf("Header 0")
        var scrollAText by mutableStateOf("A0")
        var scrollBText by mutableStateOf("B0")
        var dialogScrollText by mutableStateOf("D0")
        val weakRefs = mutableListOf<WeakReference<BirchNode>>()

        try {
            harness.setContent {
                val dialogState = rememberOverlayState(initiallyVisible = true)
                Column {
                    Text(headerText)
                    ScrollableColumn(modifier = Modifier.size(200.dp, 80.dp)) {
                        Text(scrollAText)
                    }
                    ScrollableColumn(modifier = Modifier.size(200.dp, 80.dp)) {
                        Text(scrollBText)
                    }
                    BasicDialog(state = dialogState) {
                        ScrollableColumn(modifier = Modifier.size(160.dp, 60.dp)) {
                            Text(dialogScrollText)
                        }
                    }
                }
            }
            harness.pump()
            hostContext.flushPendingUpdates()
            birch_gtk_widget_allocate_child(harness.root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()

            val col = harness.root.childAt(0)
            val scrollA = col.childAt(1).peer as GtkScrollPeer
            val scrollB = col.childAt(2).peer as GtkScrollPeer
            val dialog = col.childAt(3)
            val dialogScroll = dialog.childAt(0).peer as GtkScrollPeer
            weakRefs += listOf(
                WeakReference<BirchNode>(harness.root),
                WeakReference<BirchNode>(col),
                WeakReference<BirchNode>(col.childAt(1)),
                WeakReference<BirchNode>(col.childAt(2)),
                WeakReference<BirchNode>(dialog),
            )

            assertFalse(hostContext.isScrollPanePendingResize(scrollA.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(scrollB.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(dialogScroll.contentPane))

            // Updating an unrelated sibling must not mark any scroll pane dirty.
            headerText = "Header 1"
            harness.pump()
            assertFalse(hostContext.isScrollPanePendingResize(scrollA.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(scrollB.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(dialogScroll.contentPane))
            hostContext.flushPendingUpdates()
            birch_gtk_widget_allocate_child(harness.root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()

            // Updating text inside scrollA marks ONLY scrollA dirty.
            scrollAText = "A1-longer"
            harness.pump()
            assertTrue(hostContext.isScrollPanePendingResize(scrollA.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(scrollB.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(dialogScroll.contentPane))
            hostContext.flushPendingUpdates()
            birch_gtk_widget_allocate_child(harness.root.gtkWidget, 0f, 0f, 400f, 300f, 1f, 1f)
            drainGtkLoop()

            // Updating text inside dialog's ScrollableColumn marks ONLY dialogScroll dirty
            // and leaves background root layout intact.
            dialogScrollText = "D1-longer"
            harness.pump()
            assertFalse(hostContext.isScrollPanePendingResize(scrollA.contentPane))
            assertFalse(hostContext.isScrollPanePendingResize(scrollB.contentPane))
            assertTrue(hostContext.isScrollPanePendingResize(dialogScroll.contentPane))
            assertFalse(hostContext.rootLayoutInvalidated)
            hostContext.flushPendingUpdates()
            assertFalse(hostContext.isScrollPanePendingResize(dialogScroll.contentPane))

            // Updating scrollB marks ONLY scrollB dirty.
            scrollBText = "B1"
            harness.pump()
            assertFalse(hostContext.isScrollPanePendingResize(scrollA.contentPane))
            assertTrue(hostContext.isScrollPanePendingResize(scrollB.contentPane))
            hostContext.flushPendingUpdates()

            harness.dispose()
            harness.afterDisposeVerify()
            return weakRefs
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scopedScrollPaneDirtyingLeavesUnrelatedScrollPanesCleanAndDisposesWithoutLeaks() {
        if (!requireGtkDisplay()) return
        val refs = exerciseScopedScrollPaneDirtying()
        awaitCollectedSinglePass(refs, "GTK scoped scroll pane dirtying")
    }
}
