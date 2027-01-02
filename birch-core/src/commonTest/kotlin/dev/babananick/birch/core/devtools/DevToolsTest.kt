package dev.babananick.birch.core.devtools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.ManualFrameClock
import dev.babananick.birch.core.TestWidgetFactory
import dev.babananick.birch.core.startGlobalSnapshotNotifications
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

/**
 * DevTools counters (ROADMAP D1): per-node counters count property writes and
 * structural edits; the apply observer counts passes. Golden-value checks.
 */
class DevToolsTest {

    private val clock = ManualFrameClock()
    private val factory = TestWidgetFactory()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val root: BirchRootNode = factory.createRoot()
    private val composition = Composition(BirchApplier(root), recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private val devObserver = BirchDevTools.installObserver()

    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
    }

    @AfterTest
    fun tearDown() {
        notifications.dispose()
        devObserver.dispose()
        composition.dispose()
        recomposer.cancel()
        scope.cancel()
        FrameMonitor.reset()
    }

    private fun compose(content: @Composable @BirchComposable () -> Unit) = composition.setContent {
        CompositionLocalProvider(LocalWidgetFactory provides factory) { content() }
    }

    @Test
    fun perNodeCountersTrackWritesAndStructure() = runTest {
        var label by mutableStateOf("hello")
        var clicks by mutableStateOf(0)
        compose {
            Column {
                Text(label)
                Button(onClick = { clicks++ }) { Text("go") }
            }
        }

        val stats = root.devStats()
        // root, column, text, button, button's label
        assertEquals(5, stats.nodeCount, "nodeCount: $stats")
        // Only non-default values are written (NodeProp's equality guard) — the
        // defaults never hit the counter, so the count is small but non-zero.
        assertTrue(stats.propertyUpdates >= 3, "propertyUpdates=${stats.propertyUpdates}")
        assertTrue(stats.insertions >= 4, "insertions=${stats.insertions} (stats=$stats)")

        val before = root.devStats().propertyUpdates
        val passesBefore = BirchDevTools.applyPasses
        label = "changed"
        // Recomposition applies on the next frame; the manual clock delivers it.
        clock.sendFrame()
        // The text property write is the counter's core contract.
        assertEquals(before + 1, root.devStats().propertyUpdates, "expected exact 1 property update")
        assertEquals(1, BirchDevTools.applyPasses - passesBefore, "expected exactly 1 apply pass (no NodeProp feedback loop)")
    }

    @Test
    fun interleavedInstallAndDisposeKeepsObserverActiveWhileRefCountPositive() {
        val h1 = BirchDevTools.installObserver()
        val h2 = BirchDevTools.installObserver()
        h1.dispose()
        val passesBefore = BirchDevTools.applyPasses
        // Trigger a snapshot commit while h2 is still active.
        val s = mutableStateOf(0)
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { s.value = 1 }
        assertTrue(BirchDevTools.applyPasses > passesBefore, "observer must stay active while refcount > 0")
        h2.dispose()
        // Double dispose must be idempotent.
        h2.dispose()
    }

    @Test
    fun frameMonitorPercentilesAndFps() {
        repeat(10) { FrameMonitor.recordFrame(16_000_000L) }
        FrameMonitor.recordFrame(100_000_000L) // one long frame
        assertEquals(11, FrameMonitor.frameCount())
        // p50 of [16 ms × 10, 100 ms] is 16 ms (11 samples: index floor(10·0.5)=5).
        assertEquals(16.0, FrameMonitor.frameMsPercentile(0.5), 0.01)
        // With 11 samples p95 is still 16 ms (index 9); the max (p=1) is the outlier.
        assertEquals(16.0, FrameMonitor.frameMsPercentile(0.95), 0.01)
        assertEquals(100.0, FrameMonitor.frameMsPercentile(1.0), 0.01)
        assertTrue(FrameMonitor.fps() > 0.0)
    }

    @Test
    fun togglingOrUnmountingDevOverlayDoesNotCallOnReleaseOnBirchRoot() = runTest {
        var releaseCount = 0
        val customRoot = object : BirchRootNode() {
            override fun onRelease() {
                releaseCount++
            }
        }
        val localComp = Composition(BirchApplier(customRoot), recomposer)
        var tab by mutableStateOf(0)
        var showDev by mutableStateOf(true)
        try {
            localComp.setContent {
                CompositionLocalProvider(
                    LocalWidgetFactory provides factory,
                    LocalBirchRoot provides customRoot,
                ) {
                    if (tab == 0) {
                        Column {
                            DevOverlay(visible = showDev)
                            Text("Tab 0")
                        }
                    } else {
                        Text("Tab 1")
                    }
                }
            }
            clock.sendFrame()
            assertEquals(0, releaseCount)

            showDev = false
            clock.sendFrame()
            assertEquals(0, releaseCount)

            showDev = true
            clock.sendFrame()
            assertEquals(0, releaseCount)

            tab = 1
            clock.sendFrame()
            assertEquals(0, releaseCount)
        } finally {
            localComp.dispose()
        }
    }
}
