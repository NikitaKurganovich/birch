package dev.babananick.birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.startGlobalSnapshotNotifications
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class AnimClock : FramePulseClock() {
    private var nanos = 0L
    val hasPendingWaiter: Boolean get() = hasWaiters

    fun pumpFrames(maxFrames: Int = 120, stepNanos: Long = 16_000_000L): Int {
        var count = 0
        while (hasWaiters) {
            if (count >= maxFrames) {
                throw AssertionError("Animation exceeded frame budget ($maxFrames frames)")
            }
            nanos += stepNanos
            pulse(nanos)
            count++
        }
        return count
    }
}

private class AnimFakeBackend {
    var activeHandles: Int = 0
    private var seq = 1
    fun nextTag(kind: BirchNodeKind): String = "${kind.name}#${seq++}"
}

private class AnimPeer(
    private val backend: AnimFakeBackend,
    val kind: BirchNodeKind,
) : BirchPeer {
    val tag: String = backend.nextTag(kind)
    var isDisposed = false
        private set
    var disposeCount = 0
        private set
    var listenersConnected = kind == BirchNodeKind.Button || kind.isToggle || kind == BirchNodeKind.Host
        private set

    init {
        backend.activeHandles++
    }

    fun dispose(node: BirchNode? = null) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        listenersConnected = false
        backend.activeHandles--
        node?.let { n ->
            if (n.kind == BirchNodeKind.Button || n.kind == BirchNodeKind.RadioButton) n.onClick = null
            if (n.kind == BirchNodeKind.Switch || n.kind == BirchNodeKind.Checkbox) n.onCheckedChange = null
            if (n.kind == BirchNodeKind.Host) n.spec = null
            if (n is BirchLazyListNode) n.slotManager.disposeAll()
        }
    }

    override fun onRemoved(node: BirchNode) = dispose(node)
}

private val BirchNode.animPeer: AnimPeer get() = peer as AnimPeer

private fun BirchNode.simulateButtonClick(): Boolean {
    val p = animPeer
    if (p.isDisposed || !p.listenersConnected || !enabled) return false
    onClick?.invoke()
    return true
}

private class AnimWidgetFactory(val backend: AnimFakeBackend = AnimFakeBackend()) : WidgetFactory {
    override fun createPeer(kind: BirchNodeKind): BirchPeer = AnimPeer(backend, kind)
    override fun createLazyList(): BirchLazyListNode = BirchLazyListNode(peer = AnimPeer(backend, BirchNodeKind.LazyList))
}

private class AnimHarness {
    val backend = AnimFakeBackend()
    val clock = AnimClock()
    val factory = AnimWidgetFactory(backend)
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    val root: BirchRootNode = factory.createRoot()
    private val applier = BirchApplier(root)
    private val composition = Composition(applier, recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides root,
            ) {
                content()
            }
        }
    }

    fun pumpFrames(maxFrames: Int = 120, stepNanos: Long = 16_000_000L): Int =
        clock.pumpFrames(maxFrames, stepNanos)

    fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            applier.clear()
            root.animPeer.dispose(root)
        }
    }
}

class TransitionsAndStateTest {

    @Test
    fun crossfadeSwapsDisposeExitedEntriesAndKeepActiveClosuresFresh() = runTest {
        val harness = AnimHarness()
        try {
            var screen by mutableStateOf("A")
            var count by mutableStateOf(0)
            var clicked = ""

            harness.setContent {
                Crossfade(
                    targetState = screen,
                    animationSpec = TweenSpec(durationMillis = 64),
                ) { state ->
                    Button(onClick = { clicked = "$state:$count" }) {
                        Text("Screen $state ($count)")
                    }
                }
            }

            val crossfadeBox = harness.root.childAt(0)
            assertEquals(BirchNodeKind.Box, crossfadeBox.kind)
            val seenBoxes = mutableListOf<BirchNode>()
            seenBoxes += crossfadeBox.childAt(0)

            val swaps = listOf("B", "C", "A", "B", "C")
            for (next in swaps) {
                screen = next
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(1, crossfadeBox.childCount, "Expected 1 child after Crossfade settled to $next")
                val activeWrapper = crossfadeBox.childAt(0)
                assertEquals(1f, activeWrapper.style.opacity ?: 1f, 0.001f)
                seenBoxes += activeWrapper
            }

            // Recompose with count = 1 -> 2 on the active entry and verify no stale closure
            count = 1
            harness.pumpFrames(maxFrames = 10)
            count = 2
            harness.pumpFrames(maxFrames = 10)

            val activeWrapper = crossfadeBox.childAt(0)
            val activeBtn = activeWrapper.childAt(0)
            assertTrue(activeBtn.simulateButtonClick())
            assertEquals("C:2", clicked)

            for (box in seenBoxes) {
                if (box !== activeWrapper) {
                    assertTrue(box.animPeer.isDisposed)
                    assertEquals(1, box.animPeer.disposeCount)
                }
            }

            harness.dispose()
            assertEquals(0, harness.backend.activeHandles)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun animatedVisibilityFiveToggleCyclesMaintainTreeInvariantsAndFreshClosures() = runTest {
        val harness = AnimHarness()
        try {
            var visible by mutableStateOf(true)
            var count by mutableStateOf(0)
            var clickedCount = -1

            harness.setContent {
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(TweenSpec(durationMillis = 48)),
                    exit = fadeOut(TweenSpec(durationMillis = 48)),
                ) {
                    Button(onClick = { clickedCount = count }) {
                        Text("Visible $count")
                    }
                }
            }

            val buttons = mutableListOf<BirchNode>()
            repeat(5) {
                assertEquals(1, harness.root.childCount)
                val wrapper = harness.root.childAt(0)
                val btn = wrapper.childAt(0)
                buttons += btn

                visible = false
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(0, harness.root.childCount)
                assertTrue(wrapper.animPeer.isDisposed)
                assertTrue(btn.animPeer.isDisposed)
                assertEquals(1, btn.animPeer.disposeCount)
                assertFalse(btn.animPeer.listenersConnected)

                visible = true
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(1, harness.root.childCount)
            }

            count = 1
            harness.pumpFrames(maxFrames = 10)
            count = 2
            harness.pumpFrames(maxFrames = 10)

            val activeBtn = harness.root.childAt(0).childAt(0)
            assertTrue(activeBtn.simulateButtonClick())
            assertEquals(2, clickedCount)

            harness.dispose()
            assertEquals(0, harness.backend.activeHandles)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun animateAsStateHelpersConvergeAndHandleBoundarySpecsWithoutOverflow() = runTest {
        val harness = AnimHarness()
        try {
            var targetFloat by mutableStateOf(0f)
            var targetDp by mutableStateOf(0.dp)
            var targetColor by mutableStateOf(Color.Black)
            var observedFloat = 0f
            var observedDp = 0.dp
            var observedColor = Color.Black

            harness.setContent {
                val f by animateFloatAsState(targetFloat, tween(durationMillis = 0))
                val d by animateDpAsState(targetDp, spring(stiffness = 800f))
                val c by animateColorAsState(targetColor, tween(durationMillis = 48))
                observedFloat = f
                observedDp = d
                observedColor = c
                Text("$f:${d.value}:${c.argb}")
            }

            targetFloat = Int.MAX_VALUE.toFloat()
            targetDp = (-100).dp
            targetColor = Color.White
            harness.pumpFrames(maxFrames = 120, stepNanos = 16_000_000L)
            assertEquals(Int.MAX_VALUE.toFloat(), observedFloat)
            assertEquals(-100f, observedDp.value, 0.05f)
            assertEquals(Color.White, observedColor)

            // Huge dt frame spike on Animatable analytical spring must stay finite.
            val extremeAnim = Animatable(0f, FloatToVector)
            val scope = CoroutineScope(Dispatchers.Unconfined + harness.clock)
            try {
                val job = scope.launch {
                    extremeAnim.animateTo(-10_000f, SpringSpec())
                }
                harness.clock.pumpFrames(maxFrames = 30, stepNanos = 10_000_000_000L)
                job.cancel()
                assertTrue(extremeAnim.value.isFinite())
                assertEquals(-10_000f, extremeAnim.value, 0.1f)
            } finally {
                scope.cancel()
            }

            harness.dispose()
            assertEquals(0, harness.backend.activeHandles)
        } finally {
            harness.dispose()
        }
    }
}
