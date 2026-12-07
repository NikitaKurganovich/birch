package dev.babananick.birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import dev.babananick.birch.core.lazy.DefaultLazyKey
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyViewportWindow
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LazyScrollAnimationTest {

    private class ScriptedClock : MonotonicFrameClock {
        private val frames = Channel<Long>(Channel.UNLIMITED)

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())

        suspend fun sendFrame(nanos: Long) = frames.send(nanos)
    }

    private fun attachViewportDriver(state: LazyListState, count: Int = 200): LazyViewportWindow {
        val provider = object : LazyItemProvider {
            override val itemCount: Int = count
            override fun key(index: Int): Any = DefaultLazyKey(index)
            override fun contentType(index: Int): Any? = null

            @Composable
            override fun ItemContent(index: Int) = Unit

            override fun indexOfKey(key: Any): Int =
                (key as? DefaultLazyKey)?.index?.takeIf { it in 0 until count } ?: -1
        }
        val viewport = LazyViewportWindow()
        viewport.configure(
            itemCount = count,
            gap = 0f,
            overscan = 2,
            estimatedItemSize = 50f,
            orientation = Orientation.Vertical,
            viewportSize = 200f,
            provider = provider,
        )
        val driver = viewport.createScrollDriver {
            val snap = viewport.computeLayoutInfo(provider)
            state.updateLayoutInfo(
                firstVisibleItemIndex = snap.firstVisibleIndex,
                firstVisibleItemScrollOffset = snap.firstVisibleScrollOffset,
                layoutInfo = snap.layoutInfo,
                canScrollBackward = snap.canScrollBackward,
                canScrollForward = snap.canScrollForward,
            )
        }
        state.attachDriver(driver)
        return viewport
    }

    @Test
    fun animateScrollToItemWithTweenAdvancesSmoothlyAndLandsExact() = runTest {
        val clock = ScriptedClock()
        val state = LazyListState()
        val viewport = attachViewportDriver(state)
        val done = CompletableDeferred<Unit>()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        try {
            val job = scope.launch {
                state.animateScrollToItem(index = 20, scrollOffset = 15.dp, spec = tween(durationMillis = 120))
                done.complete(Unit)
            }

            // Initial frame captures startNanos; subsequent frames advance tween.
            clock.sendFrame(0L)
            assertTrue(state.isScrollInProgress)
            clock.sendFrame(40_000_000L)
            val midOffset = viewport.scrollOffset
            assertTrue(midOffset > 0f && midOffset < 1015f, "midOffset=$midOffset")

            var t = 60_000_000L
            while (!done.isCompleted && t < 1_000_000_000L) {
                clock.sendFrame(t)
                t += 20_000_000L
            }
            job.cancel()

            assertEquals(1015f, viewport.scrollOffset, 0.5f)
            assertEquals(20, state.firstVisibleItemIndex)
            assertEquals(15f, state.firstVisibleItemScrollOffset, 0.5f)
            assertFalse(state.isScrollInProgress)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun animateScrollToItemWithSpringSettlesAtTarget() = runTest {
        val clock = ScriptedClock()
        val state = LazyListState()
        val viewport = attachViewportDriver(state)
        val done = CompletableDeferred<Unit>()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        try {
            val job = scope.launch {
                state.animateScrollToItem(index = 10, spec = spring(stiffness = 400f))
                done.complete(Unit)
            }

            var t = 0L
            while (!done.isCompleted && t < 5_000_000_000L) {
                clock.sendFrame(t)
                t += 16_000_000L
            }
            job.cancel()

            assertTrue(done.isCompleted)
            assertEquals(500f, viewport.scrollOffset, 0.5f)
            assertEquals(10, state.firstVisibleItemIndex)
            assertFalse(state.isScrollInProgress)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun snapAndSupersedeBehavior() = runTest {
        val clock = ScriptedClock()
        val state = LazyListState()
        val viewport = attachViewportDriver(state)
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        try {
            val anim1 = scope.launch {
                state.animateScrollToItem(index = 40, spec = tween(durationMillis = 1_000))
            }
            clock.sendFrame(0L)
            clock.sendFrame(32_000_000L)
            assertTrue(viewport.scrollOffset > 0f)

            // Supersede with instant snapTo target back near index 2.
            val anim2 = scope.launch {
                state.animateScrollToItem(index = 2, spec = snap())
            }
            clock.sendFrame(64_000_000L)
            anim1.join()
            anim2.join()

            assertEquals(100f, viewport.scrollOffset, 0.5f)
            assertEquals(2, state.firstVisibleItemIndex)
            assertFalse(state.isScrollInProgress)
        } finally {
            scope.cancel()
        }
    }
}
