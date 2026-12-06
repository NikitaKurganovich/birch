@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.raylib

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchBottomSheetNode
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchDialogNode
import birch.core.BirchFlowColumnNode
import birch.core.BirchFlowRowNode
import birch.core.BirchHostNode
import birch.core.BirchLayoutNode
import birch.core.BirchNode
import birch.core.BirchPopupNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.LocalBirchRoot
import birch.core.WidgetFactory
import birch.core.devtools.DevOverlay
import birch.core.image.ImageNetworkEngine
import birch.core.image.ImageSource
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutSize
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Alignment2D
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.scale
import birch.core.ui.size
import birch.core.widgets.AlertDialog
import birch.core.widgets.BasicDialog
import birch.core.widgets.BottomSheet
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.DialogProperties
import birch.core.widgets.Host
import birch.core.widgets.Layout
import birch.core.widgets.OverlayAnimation
import birch.core.widgets.OverlayDismissReason
import birch.core.widgets.Popup
import birch.core.widgets.Row
import birch.core.widgets.Text
import birch.core.widgets.rememberBottomSheetState
import birch.core.widgets.rememberDialogState
import birch.core.widgets.rememberOverlayState
import birch.core.widgets.rememberPopupState
import birch.interop.BirchScreen
import birch.interop.mountScreen
import birch.test.RendererContractHarness
import birch.test.RendererContractTest
import birch.test.StandaloneRendererHarness
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.getenv
import platform.posix.remove
import kotlin.random.Random

private val fakeRaylibMeasurer = object : LayoutMeasurer {
    override fun measureText(node: BirchTextNode): LayoutSize =
        LayoutSize(width = (node.text.length * 8).toFloat().coerceAtMost(2000f), height = 20f)
}

/**
 * Test-only [WidgetFactory] wrapper recording created [RaylibSceneNode]s so teardown checks
 * happen purely in `nativeTest` without any tracking code in production `nativeMain`.
 */
private class TrackingRaylibWidgetFactory(
    private val delegate: RaylibWidgetFactory,
) : WidgetFactory {
    // Store WeakReferences so the test factory never pins conditionally unmounted nodes in memory.
    private val tracked = mutableListOf<WeakReference<RaylibSceneNode>>()

    private fun <T> track(node: T): T where T : BirchNode, T : RaylibSceneNode {
        tracked.add(WeakReference(node))
        return node
    }

    override fun root(): BirchRootNode = track(delegate.rootNode)
    override fun box(): BirchBoxNode = track(delegate.box() as RaylibBoxNode)
    override fun column(): BirchColumnNode = track(delegate.column() as RaylibColumnNode)
    override fun row(): BirchRowNode = track(delegate.row() as RaylibRowNode)
    override fun scrollColumn(): BirchScrollNode = track(delegate.scrollColumn() as RaylibScrollNode)
    override fun layout(): BirchLayoutNode = track(delegate.layout() as RaylibLayoutNode)
    override fun flowRow(): BirchFlowRowNode = track(delegate.flowRow() as RaylibFlowRowNode)
    override fun flowColumn(): BirchFlowColumnNode = track(delegate.flowColumn() as RaylibFlowColumnNode)
    override fun lazyList(): BirchLazyListNode = track(delegate.lazyList() as RaylibLazyListNode)
    override fun text(): BirchTextNode = track(delegate.text() as RaylibTextNode)
    override fun button(): BirchButtonNode = track(delegate.button() as RaylibButtonNode)
    override fun switch(): BirchSwitchNode = track(delegate.switch() as RaylibSwitchNode)
    override fun checkbox(): BirchCheckboxNode = track(delegate.checkbox() as RaylibCheckboxNode)
    override fun radioButton(): BirchRadioButtonNode = track(delegate.radioButton() as RaylibRadioButtonNode)
    override fun spacer(): BirchSpacerNode = track(delegate.spacer() as RaylibSpacerNode)
    override fun host(): BirchHostNode = track(delegate.host() as RaylibHostNode)
    override fun dialog(): BirchDialogNode = track(delegate.dialog() as RaylibDialogNode)
    override fun bottomSheet(): BirchBottomSheetNode = track(delegate.bottomSheet() as RaylibBottomSheetNode)
    override fun popup(): BirchPopupNode = track(delegate.popup() as RaylibPopupNode)
    override fun image(): birch.core.image.BirchImageNode = track(delegate.image() as RaylibImageNode)

    fun verifyAllDisposed() {
        for (ref in tracked) {
            val node = ref.get() ?: continue
            assertTrue(node.isDisposed, "Expected Raylib node to be disposed on teardown")
        }
        tracked.clear()
    }
}

class RaylibApplierAndMemoryTest : RendererContractTest() {

    override fun createHarness(): RendererContractHarness {
        val registry = RaylibSlotRegistry()
        val rawFactory = RaylibWidgetFactory(registry)
        val trackingFactory = TrackingRaylibWidgetFactory(rawFactory)
        return StandaloneRendererHarness(
            factory = trackingFactory,
            onClickButton = { btn ->
                val rBtn = btn as RaylibButtonNode
                val rootNode = trackingFactory.root()
                if (rBtn.isDisposed) {
                    val cx = rBtn.bounds.x + rBtn.bounds.width / 2f
                    val cy = rBtn.bounds.y + rBtn.bounds.height / 2f
                    assertFalse(dispatchClick(rBtn, cx, cy))
                } else {
                    runLayout(rootNode, 400f, 300f, measurer = fakeRaylibMeasurer)
                    val cx = rBtn.bounds.x + rBtn.bounds.width / 2f
                    val cy = rBtn.bounds.y + rBtn.bounds.height / 2f
                    assertTrue(dispatchClick(rootNode, cx, cy))
                }
            },
            nodeDisposedState = { (it as? RaylibSceneNode)?.isDisposed },
            extraDisposeNode = { (it as? RaylibSceneNode)?.dispose() },
            detachedVerifier = { node ->
                assertTrue((node as RaylibSceneNode).isDisposed)
            },
            extremeLayoutHook = { root ->
                runLayout(root, 0f, 0f, measurer = fakeRaylibMeasurer)
                runLayout(root, -100f, Float.NaN, measurer = fakeRaylibMeasurer)
                runLayout(root, Int.MAX_VALUE.toFloat(), 1f, measurer = fakeRaylibMeasurer)
                val b = (root as RaylibSceneNode).bounds
                assertTrue(b.width.isFinite() && b.height.isFinite())
            },
            onDisposeRoot = { (it as RaylibRootNode).dispose() },
            afterDisposeHook = { trackingFactory.verifyAllDisposed() },
        )
    }

    private fun awaitCollectedSinglePass(refs: List<WeakReference<*>>, label: String) {
        GC.collect()
        val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
        assertEquals(
            0,
            aliveIndices.size,
            "$label: expected all WeakReferences to be collected in single GC pass, alive indices=$aliveIndices",
        )
    }

    @Test
    fun raylibSurfacesAndFontRefcountingBalanceWithoutTestOnlyProperties() {
        // Direct BirchFonts acquire/release balance (including underflow release guard without a GL context).
        BirchFonts.acquire()
        BirchFonts.acquire()
        BirchFonts.release()
        BirchFonts.release()
        BirchFonts.release()

        // Shared BirchRaylibRuntime mount lifecycle drives BirchFonts.acquire() / BirchFonts.release().
        data class Props(val title: String, val step: Int)
        var lastPing = -1

        val screen = BirchScreen<Props, (Int) -> Unit>("raylib-test") { props, onPing ->
            Column(modifier = Modifier.size(400.dp, 300.dp)) {
                Button(onClick = { onPing(props.step) }) {
                    Text(props.title)
                }
                Host(spec = "raylib-slot")
            }
        }

        assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        val s1 = BirchRaylib.createSurface(screen, Props("First", 1), events = { lastPing = it })
        val s2 = BirchRaylib.createSurface(screen, Props("Second", 10), events = { lastPing = it })
        try {
            assertEquals(2, BirchRaylibRuntime.runtime.activeMountCount)
            s1.update(Props("Updated", 42))
            s1.tick(16_000_000L)
            s1.tick(32_000_000L)

            s1.dispose()
            s1.dispose() // idempotent double dispose
            assertEquals(1, BirchRaylibRuntime.runtime.activeMountCount)

            s2.dispose()
            assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        } finally {
            s1.dispose()
            s2.dispose()
        }

        // Exercise mounted screen layout & click dispatch directly through test factory without rootNodeForTest.
        val registry = RaylibSlotRegistry()
        val trackingFactory = TrackingRaylibWidgetFactory(RaylibWidgetFactory(registry))
        val mounted = BirchRaylibRuntime.runtime.mountScreen(
            screen = screen,
            widgetFactory = trackingFactory,
            initialProps = Props("Direct", 99),
            events = { lastPing = it },
            onDispose = {
                trackingFactory.root().onRemoved()
                registry.clear()
            },
        )
        try {
            assertEquals(1, BirchRaylibRuntime.runtime.activeMountCount)
            mounted.handle.update(Props("Clicked", 99))
            BirchRaylibRuntime.clock.tick(48_000_000L)
            runLayout(mounted.mount.rootNode, 400f, 300f, measurer = fakeRaylibMeasurer)
            val btn = mounted.mount.rootNode.childAt(0).childAt(0) as RaylibButtonNode
            assertTrue(dispatchClick(mounted.mount.rootNode, btn.bounds.x + 4f, btn.bounds.y + 4f))
            assertEquals(99, lastPing)
            mounted.handle.dispose()
            trackingFactory.verifyAllDisposed()
            assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        } finally {
            mounted.handle.dispose()
        }
    }

    @Test
    fun raylibRoundnessAndColorClampingAreSafeUnderExtremeValues() {
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 0f, 0f), Dp(Float.NaN)))
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(-20f)))
        assertTrue(roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(Float.POSITIVE_INFINITY)) in 0f..1f)
        cColor(Color(0xFF112233u), alphaMultiplier = Float.NaN)
        cColor(Color(0xFF112233u), alphaMultiplier = 5f)
    }

    private fun mountConditionalAndUnmount(harness: RendererContractHarness): List<WeakReference<BirchNode>> {
        var visible by mutableStateOf(true)
        harness.setContent {
            Column {
                if (visible) {
                    Row {
                        Button(onClick = {}) { Text("Transient Raylib") }
                        Host(spec = "transient-slot")
                    }
                }
            }
        }
        val col = harness.root.childAt(0)
        val row = col.childAt(0)
        val btn = row.childAt(0)
        val txt = btn.childAt(0)
        val host = row.childAt(1)
        val refs = listOf(WeakReference(row), WeakReference(btn), WeakReference(txt), WeakReference(host))

        visible = false
        assertEquals(1, harness.pump())
        assertTrue((row as RaylibSceneNode).isDisposed)
        assertTrue((btn as RaylibSceneNode).isDisposed)
        assertTrue((txt as RaylibSceneNode).isDisposed)
        assertTrue((host as RaylibSceneNode).isDisposed)
        return refs
    }

    private fun mountSurfaceAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val harness = createHarness()
        harness.setContent {
            Column {
                Button(onClick = {}) { Text("Owned") }
                LazyColumn(modifier = Modifier.size(200.dp, 100.dp)) {
                    items(8, key = { it }) { Text("Lazy $it") }
                }
            }
        }
        val col = harness.root.childAt(0)
        val btn = col.childAt(0)
        val txt = btn.childAt(0)
        val lazy = col.childAt(1) as RaylibLazyListNode
        runLayout(harness.root, 200f, 150f, measurer = fakeRaylibMeasurer)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference<BirchNode>(lazy),
        )
        harness.dispose()
        harness.afterDisposeVerify()
        return refs
    }

    @Test
    fun unmountedNodesAndDisposedHarnessesAreGarbageCollectedWithZeroLeaks() {
        val harness = createHarness()
        try {
            val subRefs = mountConditionalAndUnmount(harness)
            awaitCollectedSinglePass(subRefs, "Raylib conditional unmount")
            harness.dispose()
            harness.afterDisposeVerify()

            val fullRefs = mountSurfaceAndDisposeWeakRefs()
            awaitCollectedSinglePass(fullRefs, "Raylib full harness dispose")
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun raylibPreservesStyleOnLayoutImageAndOverlayNodes() {
        val harness = createHarness()
        val expectedBg = Paint.Solid(Color(0xFF112233u))
        try {
            harness.setContent {
                Column {
                    Layout(style = StyleSpec(background = expectedBg)) { Text("Custom") }
                    birch.core.widgets.Image(
                        source = ImageSource.Bytes(byteArrayOf()),
                        style = StyleSpec(opacity = 0.7f),
                    )
                    BasicDialog(
                        visible = true,
                        onDismissRequest = {},
                        style = StyleSpec(background = expectedBg),
                    ) { Text("Dialog") }
                }
            }
            val col = harness.root.childAt(0)
            val layoutNode = col.childAt(0) as RaylibLayoutNode
            val imageNode = col.childAt(1) as RaylibImageNode
            val dialogNode = col.childAt(2) as RaylibDialogNode
            assertEquals(expectedBg, layoutNode.style.background)
            assertEquals(0.7f, imageNode.style.opacity)
            assertEquals(expectedBg, dialogNode.style.background)
            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun raylibModalOverlayBlocksBackgroundClicksDispatchesEscapeAndHonorsAlignment() {
        val harness = createHarness()
        var backgroundClicks = 0
        var dialogButtonClicks = 0
        val dismissReasons = mutableListOf<OverlayDismissReason>()
        try {
            harness.setContent {
                val state = rememberOverlayState(initiallyVisible = true)
                Column(modifier = Modifier.size(400.dp, 300.dp)) {
                    Button(
                        modifier = Modifier.size(120.dp, 40.dp),
                        onClick = { backgroundClicks++ },
                    ) { Text("Bg") }
                    BasicDialog(
                        state = state,
                        properties = DialogProperties(alignment = Alignment2D.BottomEnd),
                        onDismissRequest = { dismissReasons += it },
                    ) {
                        Button(
                            modifier = Modifier.size(80.dp, 30.dp),
                            onClick = { dialogButtonClicks++ },
                        ) { Text("Ok") }
                    }
                }
            }
            runLayout(harness.root, 400f, 300f, measurer = fakeRaylibMeasurer)

            val col = harness.root.childAt(0)
            val bgBtn = col.childAt(0) as RaylibButtonNode
            val dialog = col.childAt(1) as RaylibDialogNode
            val okBtn = dialog.childAt(0) as RaylibButtonNode

            // Alignment2D.BottomEnd places dialog at right-bottom corner of 400x300 viewport
            assertTrue(dialog.bounds.x >= 300f, "Expected dialog aligned right, x=${dialog.bounds.x}")
            assertTrue(dialog.bounds.y >= 250f, "Expected dialog aligned bottom, y=${dialog.bounds.y}")

            // Click on dialog's own button succeeds
            assertTrue(dispatchClick(harness.root, okBtn.bounds.x + 5f, okBtn.bounds.y + 5f))
            assertEquals(1, dialogButtonClicks)

            // Click over background button (outside dialog) is intercepted by modal overlay (OutsideClick), background does NOT fire
            assertTrue(dispatchClick(harness.root, bgBtn.bounds.x + 5f, bgBtn.bounds.y + 5f))
            assertEquals(0, backgroundClicks)
            assertEquals(OverlayDismissReason.OutsideClick, dismissReasons.last())

            // Escape dismisses overlay
            assertTrue(dispatchEscape(harness.root))
            assertEquals(OverlayDismissReason.EscapeOrBack, dismissReasons.last())

            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun raylibImageNodeDeduplicatesStyleUpdatesAndUsesRenderDispatcher() {
        val dispatcher = RaylibFrameDispatcher()
        var dirtyCalls = 0
        val factory = RaylibWidgetFactory(
            renderDispatcher = dispatcher,
            onLayoutDirty = { dirtyCalls++ },
        )
        var fetchCalls = 0
        val image = factory.image() as RaylibImageNode
        image.networkEngine = ImageNetworkEngine { _, _ ->
            fetchCalls++
            byteArrayOf()
        }
        image.source = ImageSource.Remote("https://example.invalid/raylib-dedupe.png")
        image.onInserted()

        // Allow Dispatchers.Default coroutine to finish and enqueue onto dispatcher, then drain
        val deadline = kotlin.time.TimeSource.Monotonic.markNow() + kotlin.time.Duration.parse("2s")
        while (fetchCalls == 0 && deadline.hasNotPassedNow()) {
            dispatcher.drain()
        }
        assertEquals(1, fetchCalls)
        // Drain upload/clear task on frame thread
        repeat(5) { dispatcher.drain() }

        // Updating modifier/style/contentScale must not refetch
        image.modifier = Modifier.scale(1.5f)
        image.style = StyleSpec(opacity = 0.5f)
        image.contentScale = birch.core.image.ContentScale.Crop
        image.onUpdated()
        assertEquals(1, fetchCalls)

        image.onRelease()
        assertTrue(image.isDisposed)
    }

    @Test
    fun raylibLeavingTabWithDevOverlayToOverlaysKeepsRootAliveAndOpensOverlays() {
        val harness = createHarness()
        var tab by mutableStateOf(0)
        try {
            harness.setContent {
                CompositionLocalProvider(LocalBirchRoot provides harness.root) {
                    if (tab == 0) {
                        Column(modifier = Modifier.size(600.dp, 500.dp)) {
                            DevOverlay(visible = true)
                            Text("Birch Views")
                        }
                    } else {
                        val alertState = rememberDialogState()
                        val sheetState = rememberBottomSheetState()
                        val popupState = rememberPopupState()
                        Column(modifier = Modifier.size(600.dp, 500.dp)) {
                            Button(
                                modifier = Modifier.size(120.dp, 40.dp),
                                onClick = { alertState.show(OverlayAnimation.None) },
                            ) { Text("Alert") }
                            Button(
                                modifier = Modifier.size(120.dp, 40.dp),
                                onClick = { sheetState.show(animation = OverlayAnimation.None) },
                            ) { Text("Sheet") }
                            Button(
                                modifier = Modifier.size(120.dp, 40.dp),
                                onClick = { popupState.show(OverlayAnimation.None) },
                            ) { Text("Popup") }

                            AlertDialog(
                                state = alertState,
                                animation = OverlayAnimation.None,
                                title = { Text("Dialog") },
                                confirmButton = {
                                    Button(onClick = { alertState.dismiss(OverlayDismissReason.Programmatic, OverlayAnimation.None) }) {
                                        Text("OK")
                                    }
                                },
                            )
                            BottomSheet(
                                state = sheetState,
                                animation = OverlayAnimation.None,
                            ) {
                                Text("Sheet content")
                            }
                            Popup(
                                state = popupState,
                                animation = OverlayAnimation.None,
                            ) {
                                Text("Popup content")
                            }
                        }
                    }
                }
            }
            harness.pump()
            val raylibRoot = harness.root as RaylibRootNode
            assertFalse(raylibRoot.isDisposed)

            tab = 1
            harness.pump()
            assertFalse(raylibRoot.isDisposed, "Leaving DevOverlay tab must not dispose RaylibRootNode")

            runLayout(harness.root, 600f, 500f, measurer = fakeRaylibMeasurer)
            val col = harness.root.childAt(0)
            val alertBtn = col.childAt(0) as RaylibButtonNode
            val sheetBtn = col.childAt(1) as RaylibButtonNode
            val popupBtn = col.childAt(2) as RaylibButtonNode

            assertTrue(dispatchClick(harness.root, alertBtn.bounds.x + 10f, alertBtn.bounds.y + 10f))
            harness.pump()
            runLayout(harness.root, 600f, 500f, measurer = fakeRaylibMeasurer)
            val dialog = col.children.filterIsInstance<RaylibDialogNode>().single()
            assertTrue(dialog.presented)
            assertTrue(dialog.bounds.width > 0f && dialog.bounds.height > 0f)
            assertTrue(dialog.bounds.x >= 0f && dialog.bounds.x + dialog.bounds.width <= 600f)
            assertTrue(dispatchEscape(harness.root))
            harness.pump()

            assertTrue(dispatchClick(harness.root, sheetBtn.bounds.x + 10f, sheetBtn.bounds.y + 10f))
            harness.pump()
            runLayout(harness.root, 600f, 500f, measurer = fakeRaylibMeasurer)
            val sheet = col.children.filterIsInstance<RaylibBottomSheetNode>().single()
            assertTrue(sheet.presented)
            assertTrue(sheet.bounds.width > 0f && sheet.bounds.height > 0f)
            assertTrue(dispatchEscape(harness.root))
            harness.pump()

            assertTrue(dispatchClick(harness.root, popupBtn.bounds.x + 10f, popupBtn.bounds.y + 10f))
            harness.pump()
            runLayout(harness.root, 600f, 500f, measurer = fakeRaylibMeasurer)
            val popup = col.children.filterIsInstance<RaylibPopupNode>().single()
            assertTrue(popup.presented)
            assertTrue(popup.bounds.width > 0f && popup.bounds.height > 0f)
            assertTrue(dispatchEscape(harness.root))
            harness.pump()

            harness.dispose()
            harness.afterDisposeVerify()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun wrapTextLinesWrapsWordsPreservesNewlinesAndHandlesInfiniteWidth() {
        val measure: (String) -> Float = { it.length * 10f }

        assertEquals(listOf("hello world"), wrapTextLines("hello world", 200f, measure))
        assertEquals(listOf("alpha beta", "gamma", "delta"), wrapTextLines("alpha beta gamma delta", 100f, measure))
        assertEquals(listOf("first", "", "second line"), wrapTextLines("first\n\nsecond line", 120f, measure))
        assertEquals(listOf("a b c d", "e f"), wrapTextLines("a b c d\ne f", Float.POSITIVE_INFINITY, measure))
        assertEquals(listOf("superlongword", "next"), wrapTextLines("superlongword next", 50f, measure))
        assertEquals(listOf(""), wrapTextLines("", 50f, measure))
    }

    @Test
    fun raylibDecodesWebpBytesReadsLocalFilesAndFetchesFileUriWithoutExternalEngine() {
        val webpBytes = byteArrayOf(
            82, 73, 70, 70, 28, 0, 0, 0, 87, 69, 66, 80, 86, 80, 56, 76, 16, 0, 0, 0,
            47, 3, 64, 0, 0, 7, 16, -3, 47, 96, -1, 3, 17, -47, -1, 0,
        )
        assertEquals(".webp", detectImageExtension(webpBytes))
        val webpImg = loadImageFromBytes(webpBytes)
        assertTrue(webpImg != null, "Expected libwebp-backed WebP decoding to succeed")
        try {
            webpImg.useContents {
                assertTrue(data != null)
                assertEquals(4, width)
                assertEquals(2, height)
            }
        } finally {
            raylib.UnloadImage(webpImg)
        }

        val bmpBytes = byteArrayOf(
            0x42, 0x4D, 62, 0, 0, 0, 0, 0, 0, 0, 54, 0, 0, 0,
            40, 0, 0, 0, 2, 0, 0, 0, 1, 0, 0, 0, 1, 0, 24, 0,
            0, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, -1, 0, -1, 0, 0, 0,
        )
        assertEquals(".bmp", detectImageExtension(bmpBytes))
        val bmpImg = loadImageFromBytes(bmpBytes)
        assertTrue(bmpImg != null, "Expected BMP decoding via LoadImageFromMemory fallback")
        try {
            bmpImg.useContents {
                assertTrue(data != null)
                assertEquals(2, width)
                assertEquals(1, height)
            }
        } finally {
            raylib.UnloadImage(bmpImg)
        }

        assertNull(loadImageFromBytes(byteArrayOf()))
        assertNull(loadImageFromBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04)))

        val tmpBase = (getenv("TMPDIR")?.toKString() ?: getenv("TEMP")?.toKString() ?: "/tmp").trimEnd('/', '\\')
        val tmpPath = "$tmpBase/birch_raylib_test_${Random.nextInt(100000, 999999)}.webp"
        val file = fopen(tmpPath, "wb")
        assertTrue(file != null, "Failed to open temp file $tmpPath")
        try {
            webpBytes.usePinned { pinned ->
                val written = fwrite(pinned.addressOf(0), 1.convert(), webpBytes.size.convert(), file)
                assertEquals(webpBytes.size.convert(), written)
            }
        } finally {
            fclose(file)
        }

        try {
            val readBack = readRaylibFileBytes(tmpPath)
            assertTrue(readBack != null && readBack.contentEquals(webpBytes), "Local file bytes mismatch")

            if (tmpPath.startsWith("/")) {
                val uriBytes = fetchRaylibUriBytes("file://$tmpPath")
                assertTrue(uriBytes != null && uriBytes.contentEquals(webpBytes), "file:// URI bytes mismatch")
                val headerUriBytes = fetchRaylibUriBytes("file://$tmpPath", mapOf("X-Birch-Test" to "1"))
                assertTrue(headerUriBytes != null && headerUriBytes.contentEquals(webpBytes), "file:// URI with headers mismatch")
            }

            assertNull(readRaylibFileBytes(""))
            assertNull(readRaylibFileBytes("${tmpPath}.missing"))
            assertNull(fetchRaylibUriBytes("file://${tmpPath}.missing"))
        } finally {
            remove(tmpPath)
        }
    }
}
