@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Text
import kotlinx.coroutines.Dispatchers
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativeMemoryLeakTest {

    private fun clobberStack(): Long {
        val buf = LongArray(256) { it.toLong() }
        return buf.sum()
    }

    private fun awaitCollected(refs: List<WeakReference<*>>, label: String) {
        clobberStack()
        GC.collect()
        val alive = refs.count { it.get() != null }
        assertEquals(0, alive, "$label: expected all WeakReferences to be collected, $alive still alive")
    }

    private fun mountConditionalSubtreeAndUnmount(
        harness: RecompositionBudgetHarness,
    ): List<WeakReference<BirchNode>> {
        var show by mutableStateOf(true)
        var counter by mutableStateOf(0)
        harness.setContent {
            Column {
                if (show) {
                    Row {
                        Button(onClick = { counter++ }) {
                            Text("Subtree $counter")
                        }
                        Host(spec = "native-host")
                    }
                }
            }
        }

        val outerCol = harness.root.childAt(0)
        val row = outerCol.childAt(0)
        val button = row.childAt(0)
        val text = button.childAt(0)
        val host = row.childAt(1)
        val refs = listOf(
            WeakReference(row),
            WeakReference(button),
            WeakReference(text),
            WeakReference(host),
        )

        show = false
        harness.pumpFrames(maxFrames = 10)
        assertEquals(0, outerCol.childCount)
        return refs
    }

    @Test
    fun unmountedConditionalSubtreeNodesAreGarbageCollected() {
        val harness = RecompositionBudgetHarness()
        try {
            val unmountedRefs = mountConditionalSubtreeAndUnmount(harness)
            awaitCollected(unmountedRefs, "conditional subtree unmount")
        } finally {
            harness.dispose()
        }
        assertEquals(0, harness.backend.activeNativeHandles)
    }

    private fun mountFullRuntimeAndDispose(
        backend: RecordingFakeBackend,
    ): List<WeakReference<BirchNode>> {
        val clock = BudgetFrameClock()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
        )
        val factory = RecordingWidgetFactory(backend)
        var capturedLazy: RecordingLazyListFake? = null
        val mount = runtime.mount(factory) {
            Column {
                Button(onClick = {}) {
                    Text("Top")
                }
                LazyColumn {
                    items(20, key = { "k-$it" }) { idx ->
                        Text("Row $idx")
                    }
                }
            }
        }
        val col = mount.rootNode.childAt(0)
        val btn = col.childAt(0)
        val btnText = btn.childAt(0)
        val lazy = col.childAt(1) as RecordingLazyListFake
        capturedLazy = lazy
        lazy.bindWindow(0..4)
        val slotRoots = lazy.activeSlotsInOrder().map { it.root }
        val slotTexts = slotRoots.map { it.childAt(0) }

        val refs = buildList<WeakReference<BirchNode>> {
            add(WeakReference(mount.rootNode))
            add(WeakReference(col))
            add(WeakReference(btn))
            add(WeakReference(btnText))
            add(WeakReference(lazy))
            slotRoots.forEach { add(WeakReference<BirchNode>(it)) }
            slotTexts.forEach { add(WeakReference<BirchNode>(it)) }
        }

        mount.dispose()
        (mount.rootNode as RecordingRootFake).dispose()
        assertTrue(capturedLazy.isDisposed)
        return refs
    }

    @Test
    fun disposedBirchRuntimeMountAndLazySlotsAreGarbageCollected() {
        val backend = RecordingFakeBackend()
        val refs = mountFullRuntimeAndDispose(backend)
        assertEquals(0, backend.activeNativeHandles)
        awaitCollected(refs, "full runtime mount dispose")
    }
}
