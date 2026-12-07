package dev.babananick.birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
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
    fun nextTag(kind: String): String = "$kind#${seq++}"
}

private class AnimLifecycle(
    private val backend: AnimFakeBackend,
    val tag: String,
    initialListener: Boolean = false,
) {
    var isDisposed = false
        private set
    var disposeCount = 0
        private set
    var listenersConnected = initialListener
        private set

    init {
        backend.activeHandles++
    }

    fun dispose(extra: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        listenersConnected = false
        backend.activeHandles--
        extra?.invoke()
    }
}

private interface AnimTrackedNode {
    val isDisposed: Boolean
    val disposeCount: Int
    val listenersConnected: Boolean
    fun disposePeer()
}

private class AnimRootFake(backend: AnimFakeBackend) : BirchRootNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Root"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimBoxFake(backend: AnimFakeBackend) : BirchBoxNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Box"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimColFake(backend: AnimFakeBackend) : BirchColumnNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Col"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimRowFake(backend: AnimFakeBackend) : BirchRowNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Row"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimScrollFake(backend: AnimFakeBackend) : BirchScrollNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Scroll"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimLazyFake(backend: AnimFakeBackend) : BirchLazyListNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Lazy"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
    override fun disposePeer() = life.dispose { slotManager.disposeAll() }
}

private class AnimTextFake(backend: AnimFakeBackend) : BirchTextNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Text"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimBtnFake(backend: AnimFakeBackend) : BirchButtonNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Btn"), initialListener = true)
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    fun simulateClick(): Boolean {
        if (isDisposed || !listenersConnected || !enabled) return false
        onClick()
        return true
    }
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose { onClick = {} }
}

private class AnimSwitchFake(backend: AnimFakeBackend) : BirchSwitchNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Switch"), initialListener = true)
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose { onCheckedChange = null }
}

private class AnimCheckboxFake(backend: AnimFakeBackend) : BirchCheckboxNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Checkbox"), initialListener = true)
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose { onCheckedChange = null }
}

private class AnimRadioButtonFake(backend: AnimFakeBackend) : BirchRadioButtonNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("RadioButton"), initialListener = true)
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose { onClick = null }
}

private class AnimSpacerFake(backend: AnimFakeBackend) : BirchSpacerNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Spacer"))
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose()
}

private class AnimHostFake(backend: AnimFakeBackend) : BirchHostNode(), AnimTrackedNode {
    private val life = AnimLifecycle(backend, backend.nextTag("Host"), initialListener = true)
    override val isDisposed: Boolean get() = life.isDisposed
    override val disposeCount: Int get() = life.disposeCount
    override val listenersConnected: Boolean get() = life.listenersConnected
    override fun onRemoved() = disposePeer()
    override fun disposePeer() = life.dispose { spec = null }
}

private class AnimWidgetFactory(val backend: AnimFakeBackend = AnimFakeBackend()) : WidgetFactory {
    override fun root(): BirchRootNode = AnimRootFake(backend)
    override fun box(): BirchBoxNode = AnimBoxFake(backend)
    override fun column(): BirchColumnNode = AnimColFake(backend)
    override fun row(): BirchRowNode = AnimRowFake(backend)
    override fun scrollColumn(): BirchScrollNode = AnimScrollFake(backend)
    override fun lazyList(): BirchLazyListNode = AnimLazyFake(backend)
    override fun text(): BirchTextNode = AnimTextFake(backend)
    override fun button(): BirchButtonNode = AnimBtnFake(backend)
    override fun switch(): BirchSwitchNode = AnimSwitchFake(backend)
    override fun checkbox(): BirchCheckboxNode = AnimCheckboxFake(backend)
    override fun radioButton(): BirchRadioButtonNode = AnimRadioButtonFake(backend)
    override fun spacer(): BirchSpacerNode = AnimSpacerFake(backend)
    override fun host(): BirchHostNode = AnimHostFake(backend)
}

private class AnimHarness {
    val backend = AnimFakeBackend()
    val clock = AnimClock()
    val factory = AnimWidgetFactory(backend)
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    val root = factory.root() as AnimRootFake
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
            root.disposePeer()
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

            val crossfadeBox = harness.root.childAt(0) as AnimBoxFake
            val seenBoxes = mutableListOf<AnimBoxFake>()
            seenBoxes += crossfadeBox.childAt(0) as AnimBoxFake

            val swaps = listOf("B", "C", "A", "B", "C")
            for (next in swaps) {
                screen = next
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(1, crossfadeBox.childCount, "Expected 1 child after Crossfade settled to $next")
                val activeWrapper = crossfadeBox.childAt(0) as AnimBoxFake
                assertEquals(1f, activeWrapper.style.opacity ?: 1f, 0.001f)
                seenBoxes += activeWrapper
            }

            // Recompose with count = 1 -> 2 on the active entry and verify no stale closure
            count = 1
            harness.pumpFrames(maxFrames = 10)
            count = 2
            harness.pumpFrames(maxFrames = 10)

            val activeWrapper = crossfadeBox.childAt(0) as AnimBoxFake
            val activeBtn = activeWrapper.childAt(0) as AnimBtnFake
            assertTrue(activeBtn.simulateClick())
            assertEquals("C:2", clicked)

            for (box in seenBoxes) {
                if (box !== activeWrapper) {
                    assertTrue(box.isDisposed)
                    assertEquals(1, box.disposeCount)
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

            val buttons = mutableListOf<AnimBtnFake>()
            repeat(5) {
                assertEquals(1, harness.root.childCount)
                val wrapper = harness.root.childAt(0) as AnimBoxFake
                val btn = wrapper.childAt(0) as AnimBtnFake
                buttons += btn

                visible = false
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(0, harness.root.childCount)
                assertTrue(wrapper.isDisposed)
                assertTrue(btn.isDisposed)
                assertEquals(1, btn.disposeCount)
                assertFalse(btn.listenersConnected)

                visible = true
                harness.pumpFrames(maxFrames = 30, stepNanos = 16_000_000L)
                assertEquals(1, harness.root.childCount)
            }

            count = 1
            harness.pumpFrames(maxFrames = 10)
            count = 2
            harness.pumpFrames(maxFrames = 10)

            val activeBtn = (harness.root.childAt(0) as AnimBoxFake).childAt(0) as AnimBtnFake
            assertTrue(activeBtn.simulateClick())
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
